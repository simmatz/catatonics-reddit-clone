# Resilience: timeouts, retries and connection pool

How `reddit-api` behaves when a dependency is slow or unreachable (course chaos stage 2 adds network latency and packet loss).
The rule: every call that leaves the Pod has a timeout, retries are few and use backoff with jitter, and the pool is bounded,
so a slow dependency makes requests fail fast instead of holding threads and connections.

- **Tested**: we did it and measured the result.
- **Predicted**: we expect it from the configuration. Not tried yet.

## Dependencies and their limits

| Dependency                     | Timeout                                                                                          | Retry                                              | Where                                       |
|--------------------------------|--------------------------------------------------------------------------------------------------|----------------------------------------------------|---------------------------------------------|
| PostgreSQL, getting connection | `hikari.connection-timeout` 3 s, pool of 10, `validation-timeout` 2 s                            | no                                                 | `application.yml`                           |
| PostgreSQL, connecting         | `connectTimeout=3` s                                                                             | no (Hikari opens a new connection on next use)     | JDBC URL                                    |
| PostgreSQL, one statement      | `statement_timeout` 4 s and `lock_timeout` 2 s (server), `socketTimeout=6` s (client)            | no                                                 | JDBC URL                                    |
| PostgreSQL, one transaction    | `spring.transaction.default-timeout` 12 s, `idle_in_transaction_session_timeout` 15 s            | no                                                 | `application.yml`                           |
| Silo (S3), every call          | connect 2 s, write 3 s, read 3 s (each socket operation, not the whole transfer)                 | read, bucket check: 3 attempts; upload, delete: no | `StorageConfig`, `MinioFileStorageService`  |
| Keycloak keys (JWKS)           | not set by us, the defaults of Spring Security apply (keys are cached, only on a cache miss)     | no                                                 | Spring Boot auto-configuration              |
| RabbitMQ (STOMP relay)         | not on the request path: the event is sent after the commit and a failure is only logged         | no                                                 | `PostEventBroadcaster`                      |

### Database

- **Bounded pool.** `maximum-pool-size: 10` per Pod, so at most 20 connections with 2 Pods and 50 when production is scaled to 5 Pods. Tomcat has up to 200 threads, so under load
  most requests wait for a connection. They wait at most 3 s and then fail.
- **Three layers, so a stalled network is also cut.** The server cuts a slow statement after 4 s (`statement_timeout`). If packets are lost,
  the answer of the server never arrives, so the driver gives up after 6 s (`socketTimeout`). Hikari throws the broken connection away and opens a new one.
  `tcpKeepAlive` and Hikari's `keepalive-time` (30 s) find connections that died silently while idle.
- **Transactions are capped** at 12 s, and a transaction that sits idle is closed by the server after 15 s, so a request that died halfway
  does not hold its connection and row locks.
- **Liquibase** has its own connection (`spring.liquibase.url`) and is not limited by these settings: a migration may be long and runs only at start.

### Object storage

- The MinIO client waits minutes by default, so `StorageConfig` sets all three timeouts explicitly.
- **Retries** (`BoundedRetry`): at most 3 attempts. The wait before the next attempt is random between 0 and `min(500 ms, 100 ms * 2^n)`
  (exponential backoff with full jitter), so both replicas do not retry at the same instant against a Silo that is just coming back.
- **Only transient failures are retried:** timeouts, refused connections and 5xx answers. An S3 error answer (not found, access denied) is final.
- **Only reads are retried:** the bucket check and `GetObject`. `DeleteObject` has one attempt: it runs only when an image is replaced, and the
  user can repeat the upload. `PutObject` is not retried either: its body is a one-shot stream that the failed attempt may have used up. The timeouts apply, and the user can repeat the upload (the storage key is new for every upload).
- Every attempt is its own span (`S3 GetObject`, ...), so a retry is visible in a trace.

### What the user sees

A call that hits its timeout ends as a failed request (HTTP 500 from the generic handler). It counts against the availability SLO
([phase4-slo.md](../analysis/phase4-slo.md)), but it is fast: the thread and the connection are free again after a few seconds.

## Time budget and the ingress timeout

The timeouts must be shorter than the time after which the Ingress (Traefik) gives up. Otherwise Traefik answers `504`
and the API goes on working for a client that has left.

| Path           | Worst case in the API (all limits hit)                                                                                                                                              |
|----------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Read posts     | 3 s waiting for a connection + 4 s statement, so about 7 s, never more than the 12 s transaction cap                                                                                |
| Download image | database as above, then 3 attempts of up to 3 s and 2 backoffs of at most 0.5 s, about 10 s more                                                                                    |
| Upload image   | database as above, then one delete (only when replacing) and one upload, each limited per socket operation. The 12 s cap covers only the database work, so it is no hard limit here |
| Token check    | defaults of Spring Security for loading the keys, only on a cache miss                                                                                                              |

These are upper bounds that need several failures at once. A single timeout is the usual case, so 2-4 s. The SLO is 95 % of requests
within 500 ms ([phase4-slo.md](../analysis/phase4-slo.md)), so every timeout is far above a normal request and only cuts requests that would not finish anyway.

**Ingress timeout: not confirmed.** The central Traefik of the course cluster is not configured by us, and the course pages do not state its timeout.
We assume the Traefik default (60 s read timeout at the entrypoint). Our worst cases above are well below it for reads and downloads. **Predicted.**
## Probes

The liveness probe of `reddit-api` has `timeoutSeconds: 3` (the Kubernetes default is 1 s), so a slow answer under CPU stress or packet loss
does not restart a healthy Pod. `/healthz` checks no dependency on purpose, and `/readyz` does not check the database either
([health-checks.md](health-checks.md)).
