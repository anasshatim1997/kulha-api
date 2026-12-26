package ma.kulha.notification.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import ma.kulha.support.AbstractApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class NotificationOutboxRelayIntegrationTest extends AbstractApiIntegrationTest {

    @Autowired
    PlatformTransactionManager transactionManager;

    @Test
    void nackSchedulesRetryAndLaterAckMarksEventPublished() {
        jdbc.sql("DELETE FROM notification.outbox_events").update();
        UUID eventId = insertOutboxEvent("notification.created", 0);
        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        NotificationOutboxRelay relay = new NotificationOutboxRelay(jdbc, rabbit, transactionManager);

        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(false, "broker nack"));
            return null;
        }).when(rabbit).convertAndSend(anyString(), anyString(), anyString(), any(CorrelationData.class));

        relay.publishPending();

        var retry = jdbc.sql("""
                SELECT attempt_count, published_at, dead_lettered_at, available_at
                FROM notification.outbox_events WHERE id=:id
                """).param("id", eventId)
                .query((rs, row) -> new RetryState(rs.getInt("attempt_count"), rs.getObject("published_at"),
                        rs.getObject("dead_lettered_at"), rs.getObject("available_at", java.time.OffsetDateTime.class))).single();
        assertThat(retry.attemptCount()).isEqualTo(1);
        assertThat(retry.publishedAt()).isNull();
        assertThat(retry.deadLetteredAt()).isNull();
        assertThat(retry.availableAt().toInstant()).isAfter(java.time.Instant.now());

        jdbc.sql("UPDATE notification.outbox_events SET available_at=now()-interval '1 second' WHERE id=:id")
                .param("id", eventId).update();
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(true, "ack"));
            return null;
        }).when(rabbit).convertAndSend(anyString(), anyString(), anyString(), any(CorrelationData.class));

        relay.publishPending();

        var published = jdbc.sql("""
                SELECT attempt_count, published_at
                FROM notification.outbox_events WHERE id=:id
                """).param("id", eventId)
                .query((rs, row) -> new PublishedState(rs.getInt("attempt_count"), rs.getObject("published_at"))).single();
        assertThat(published.attemptCount()).isEqualTo(2);
        assertThat(published.publishedAt()).isNotNull();
    }

    @Test
    void tenthFailedAttemptMovesEmailPayloadToDeadLetterAndScrubsIt() {
        jdbc.sql("DELETE FROM notification.outbox_events").update();
        UUID eventId = insertOutboxEvent("email.requested", 9);
        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(false, "broker nack"));
            return null;
        }).when(rabbit).convertAndSend(anyString(), anyString(), anyString(), any(CorrelationData.class));

        new NotificationOutboxRelay(jdbc, rabbit, transactionManager).publishPending();

        var deadLetter = jdbc.sql("""
                SELECT attempt_count, dead_lettered_at, payload::text AS payload
                FROM notification.outbox_events WHERE id=:id
                """).param("id", eventId)
                .query((rs, row) -> new DeadLetterState(rs.getInt("attempt_count"),
                        rs.getObject("dead_lettered_at"), rs.getString("payload"))).single();
        assertThat(deadLetter.attemptCount()).isEqualTo(10);
        assertThat(deadLetter.deadLetteredAt()).isNotNull();
        assertThat(deadLetter.payload()).isEqualTo("{}");
    }

    @Test
    void recordsPublishedOutboxEventsAndClaimBatchSize() throws Exception {
        jdbc.sql("DELETE FROM notification.outbox_events").update();
        UUID eventId = insertOutboxEvent("notification.created", 0);
        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(true, "ack"));
            return null;
        }).when(rabbit).convertAndSend(anyString(), anyString(), anyString(), any(CorrelationData.class));
        SimpleMeterRegistry metrics = new SimpleMeterRegistry();
        NotificationOutboxRelay relay = new NotificationOutboxRelay(jdbc, rabbit, transactionManager, metrics);

        relay.publishPending();

        assertThat(metrics.counter("kulha.notification.outbox.published").count()).isEqualTo(1);
        assertThat(metrics.get("kulha.notification.outbox.last_claim_batch").gauge().value()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM notification.outbox_events WHERE id=:id AND published_at IS NOT NULL")
                .param("id", eventId).query(Long.class).single()).isEqualTo(1L);
    }

    @Test
    void resumesOutboxPollingAfterTransactionCreationIsTemporarilyUnavailable() throws Exception {
        jdbc.sql("DELETE FROM notification.outbox_events").update();
        UUID eventId = insertOutboxEvent("notification.created", 0);
        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            correlation.getFuture().complete(new CorrelationData.Confirm(true, "ack"));
            return null;
        }).when(rabbit).convertAndSend(anyString(), anyString(), anyString(), any(CorrelationData.class));

        AtomicBoolean unavailable = new AtomicBoolean(true);
        PlatformTransactionManager recoveringManager = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                if (unavailable.compareAndSet(true, false)) {
                    throw new CannotCreateTransactionException("simulated transient PostgreSQL interruption");
                }
                return transactionManager.getTransaction(definition);
            }

            @Override
            public void commit(TransactionStatus status) {
                transactionManager.commit(status);
            }

            @Override
            public void rollback(TransactionStatus status) {
                transactionManager.rollback(status);
            }
        };
        NotificationOutboxRelay relay = new NotificationOutboxRelay(jdbc, rabbit, recoveringManager);

        relay.publishPending();
        assertThat(jdbc.sql("SELECT count(*) FROM notification.outbox_events WHERE id=:id AND published_at IS NOT NULL")
                .param("id", eventId).query(Long.class).single()).isZero();

        Thread.sleep(1250);
        relay.publishPending();

        assertThat(jdbc.sql("SELECT count(*) FROM notification.outbox_events WHERE id=:id AND published_at IS NOT NULL")
                .param("id", eventId).query(Long.class).single()).isEqualTo(1L);
        org.mockito.Mockito.verify(rabbit).convertAndSend(anyString(), anyString(), anyString(), any(CorrelationData.class));
    }

    private UUID insertOutboxEvent(String eventType, int attempts) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO notification.outbox_events
                    (id, aggregate_type, aggregate_id, event_type, payload, attempt_count)
                VALUES (:id, 'USER', :aggregateId, :eventType, CAST(:payload AS jsonb), :attempts)
                """).param("id", id).param("aggregateId", UUID.randomUUID()).param("eventType", eventType)
                .param("payload", "{\"email\":\"private@example.test\",\"body\":\"secret\"}")
                .param("attempts", attempts).update();
        return id;
    }

    private record RetryState(int attemptCount, Object publishedAt, Object deadLetteredAt,
                              java.time.OffsetDateTime availableAt) {}
    private record PublishedState(int attemptCount, Object publishedAt) {}
    private record DeadLetterState(int attemptCount, Object deadLetteredAt, String payload) {}
}
