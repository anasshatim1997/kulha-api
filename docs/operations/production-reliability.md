# Production reliability and runtime verification

## Document security prerequisites

Set these values in the production secret/configuration manager before deploying the API:

- `KULHA_DOCUMENTS_ENCRYPTION_KEY_BASE64`: a stable Base64-encoded AES-256 key (32 random bytes).
- `KULHA_DOCUMENT_SCANNER_ENABLED=true`.
- `KULHA_CLAMAV_HOST`: the private ClamAV service hostname.
- `KULHA_CLAMAV_PORT=3310`, unless the scanner service uses a different port.
- `KULHA_CLAMAV_TIMEOUT_MS=10000`, adjusted only to the scanner service's measured response budget.

Generate a key once with `openssl rand -base64 32`, then store that value as a durable secret. Do not regenerate it on container restart, share it in frontend configuration, commit it, or use one key per replica. All replicas that read existing documents must use the same key.

The current document format stores a fresh 96-bit AES-GCM nonce followed by the authenticated ciphertext. It does not store a key identifier or support multiple decryption keys. Replacing the configured key without first migrating every encrypted document makes existing documents unreadable. Back up both the encrypted document store and the key using independent protected backup controls. A key rotation therefore requires a controlled migration that reads with the old key, writes every document with the new key, validates read-back, and only then switches the active secret. Keep the old key available until all backups and document copies that depend on it have passed their retention period.

Production startup rejects a missing or malformed 32-byte encryption key and rejects a disabled malware scanner. Scanner connection errors, protocol errors, and timeouts fail the upload; they do not fall back to the no-op scanner.

## Database migration lineage

Versions 31 through 34 are the established merchant-document workflow migrations and must remain immutable. Reservation credential indexing and legacy expired-inventory backfill are delivered as V35 and V36 respectively. Never repurpose an applied Flyway version; add a new forward migration instead.

## Runtime metrics

The API exposes authenticated Actuator health and metrics endpoints. Use the existing HikariCP and JVM meters together with these application meters:

| Meter | Meaning |
| --- | --- |
| `hikaricp.connections.active` | Connections currently checked out |
| `hikaricp.connections.idle` | Idle pooled connections |
| `hikaricp.connections.pending` | Threads waiting for a connection |
| `hikaricp.connections.max` | Configured maximum connections |
| `hikaricp.connections.acquire` | Connection acquisition latency |
| `hikaricp.connections.usage` | Connection hold duration |
| `jvm.gc.pause` | JVM garbage-collection pause duration |
| `kulha.scheduler.active` | Scheduled executor threads currently running |
| `kulha.scheduler.queued` | Scheduled tasks waiting in the executor |
| `kulha.scheduler.pool.size` | Scheduled executor pool size |
| `kulha.scheduler.completed` | Completed scheduled task count |
| `kulha.notification.outbox.claim.failures` | Failed outbox claims |
| `kulha.notification.outbox.last_claim_batch` | Most recent outbox claim batch size |
| `kulha.notification.outbox.published` | Successfully published outbox events |
| `kulha.notification.outbox.retries` | Per-event retries scheduled |
| `kulha.notification.outbox.dead_lettered` | Events moved to dead letter |
| `kulha.search.index.pending` | Offer IDs waiting for Elasticsearch indexing |
| `kulha.search.index.failures` | Failed indexing batches |
| `kulha.search.indexed.offers` | Offers in successfully processed batches |

Metrics are cumulative counters or instantaneous gauges as indicated by their type. Compare deltas over time; do not interpret a non-zero cumulative counter as an active incident.

## Database connection diagnosis

The current application configuration uses a 10-connection maximum pool, a 2-connection minimum idle pool, a 30-second acquisition timeout, a 29-minute maximum connection lifetime, a 2-minute keepalive interval, a 5-second validation timeout, and a 10-minute idle timeout. These settings were not increased or changed during this patch because the production provider's connection-kill policy and raw incident trace were not available.

Before changing lifetimes, obtain the provider's server-side idle timeout, transaction/pooler mode, TCP idle timeout, and maintenance/restart policy. Compare those values with Hikari's maximum lifetime and keepalive interval. Capture the database server log for each SQLState `08003`, the pool active/idle/pending counts, connection acquisition and usage percentiles, PostgreSQL `pg_stat_activity`, and the application host's CPU throttling, restart, suspension, GC, and clock-adjustment evidence. This separates provider/network termination from leaked connections, long transactions, scheduler contention, and host pauses.

## 90-minute soak procedure

Run this against the production-equivalent deployment, not against an isolated unit-test JVM:

1. Run for at least 90 uninterrupted minutes with representative concurrent offer browsing, reservation creation/cancellation, reservation expiry, document scanning, notification publication, and offer indexing.
2. Sample the meters above and database activity once per minute. Record application errors, SQLState `08003`, connection acquisition timeouts, active/pending connection counts, scheduler active/queued counts, outbox oldest-unpublished age and pending/dead-letter counts, and Elasticsearch indexing backlog/failure deltas.
3. During the test, introduce a controlled PostgreSQL connection interruption and a separate Elasticsearch timeout in the test environment. Restore each service and verify that connections are reacquired, scheduled processing resumes, outbox rows progress, and the indexing backlog drains.
4. Retain the exact application commit, environment/provider settings, timestamps, metric exports, PostgreSQL logs, Elasticsearch logs, and test workload profile with the result.

A pass requires no steadily growing connection waiters or scheduler queue, no unrecovered task, no unbounded retry growth, no duplicate reservation inventory release, and eventual outbox/index backlog recovery after each injected transient failure. Record the observed values and any dead-lettered event IDs in the release evidence.
