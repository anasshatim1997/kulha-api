package ma.kulha.offer.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

class OfferSchedulingConfigTest {
    @Test
    void isolatesScheduledJobsAndExposesExecutorHealthMetrics() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(OfferSchedulingConfig.class)) {
            ThreadPoolTaskScheduler scheduler = context.getBean(ThreadPoolTaskScheduler.class);
            ScheduledThreadPoolExecutor executor = scheduler.getScheduledThreadPoolExecutor();
            SimpleMeterRegistry registry = new SimpleMeterRegistry();
            context.getBean(io.micrometer.core.instrument.binder.MeterBinder.class).bindTo(registry);

            assertThat(executor.getCorePoolSize()).isEqualTo(4);
            assertThat(registry.get("kulha.scheduler.pool.size").gauge().value()).isEqualTo(4);
            assertThat(registry.get("kulha.scheduler.threads").gauge().value()).isZero();
            assertThat(registry.get("kulha.scheduler.active").gauge().value()).isZero();
            assertThat(registry.get("kulha.scheduler.queued").gauge().value()).isZero();
            assertThat(registry.get("kulha.scheduler.completed").functionCounter().count()).isZero();
        }
    }
}
