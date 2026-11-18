## Observability Gap Analysis

### Incident Investigation Questions and Dashboard Coverage

| Incident question                                                  | Answered by dashboard?                                                                                | Dashboard panel                                               | Detection time                                                                 |
|--------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------|---------------------------------------------------------------|--------------------------------------------------------------------------------|
| Is the backend application running and available?                  | Yes, basic availability is shown.                                                                     | Application Status                                            | Approximately 15 seconds or more, depending on dashboard refresh.              |
| Is the PostgreSQL database available?                              | Yes, database status is shown.                                                                        | Database Status                                               | Approximately 15 seconds or more, depending on dashboard refresh.              |
| Has application response time increased, particularly p95 latency? | Yes. The p95 panel shows the time that 95% of the requests stay under (see the histogram note below). | API latency p95; HTTP Latency - Average Response Time         | Depends on metric collection, the 5-minute query window and dashboard refresh. |
| Are HTTP errors increasing?                                        | Yes, the error rate is displayed, although individual error causes are not shown.                     | HTTP Errors - Error Rate                                      | Depends on metric collection, query window and dashboard refresh.              |
| Are CPU and memory usage approaching resource limits?              | Partially. Usage is visible, but resource limits are not displayed alongside it.                      | Application Pods - CPU Usage; Application Pods - Memory Usage | Approximately 15 seconds or more, depending on dashboard refresh.              |

**Detection time note:** The metrics are scraped by the course VictoriaMetrics agent; its scrape interval is not set in our repository. Changes in metrics become visible after the next scrape, with additional delays depending on dashboard refresh settings and the query windows (for example `[5m]` in `rate()`). Actual detection times may vary.

**Histogram note:** Until 2026-11-18 the latency histogram used the OpenTelemetry default buckets (`0, 5, 10 … 10000`), which are meant for milliseconds, while the values are recorded in seconds.
Every request fell into the `le="5.0"` bucket, so a p95 query always returned about 4.75 s whatever the real latency was. The buckets are now `0.005 … 10` seconds, and the p95 panel shows real values.

### Dashboard Findings

The dashboard provides information about application availability, database availability, HTTP traffic, error rates, response times, and resource usage.

During the observed period, both the application and database status panels displayed **UP**. The HTTP error rate was approximately 0%, while temporary increases in CPU usage, request rate, and average response time were visible.

The dashboard has several limitations:

- It does not show detailed causes of HTTP errors.
- It does not directly compare CPU and memory usage against configured resource limits.
- The deployment table shows the image, but not clearly which commit runs. The data exists: the image tag is the 8-character commit SHA (for example `reddit-api:c5f75120`), and the metrics `app_build` and `app_commit_timestamp_seconds` carry the version.
- It does not show the disk usage of the Longhorn volumes of the databases and Silo (PVCs `postgres-data-reddit-db-0`, `postgres-data-reddit-keycloak-db-0`, `silo-data-silo-0`). A full volume would stop the database without any warning on the dashboard.

### Failure Injection Test

The database was stopped in our namespace to see what the dashboard shows and how fast.

```bash
kubectl scale statefulset reddit-db --replicas=0
kubectl get pods -w
kubectl scale statefulset reddit-db --replicas=1
```

| Observation                                       | Expected                                     | Result |
|---------------------------------------------------|----------------------------------------------|--------|
| `reddit-api` Pod becomes `0/1`                    | after about 30 s (3 failed readiness probes) |        |
| `reddit-api` restarts                             | no restart (liveness does not check the DB)  |        |
| Database Status panel shows DOWN                  |                                              |        |
| Application Status panel                          |                                              |        |
| HTTP Errors panel                                 |                                              |        |
| Time until everything is `1/1` after scaling back |                                              |        |

### Readiness Probe and Database Dependency Analysis

The probes use our own endpoints in `HealthController` (configured in `infra/k8s/reddit-api-deployment.yaml`):

| Probe     | Path       | Settings                            | Checks                                     |
|-----------|------------|-------------------------------------|--------------------------------------------|
| startup   | `/healthz` | every 10 s, up to 30 failures       | only that the application answers          |
| readiness | `/readyz`  | every 10 s, timeout 3 s, 3 failures | database connection (`Connection.isValid`) |
| liveness  | `/healthz` | every 20 s, 3 failures              | only that the application answers          |

The Actuator readiness group (`readinessState,db` in `application.yml`) still exists, but no probe uses it.
Database availability directly affects readiness through `/readyz`.

If PostgreSQL becomes unavailable for long enough, the readiness probe may fail repeatedly, causing the `reddit-api` pod to become `NotReady`. Kubernetes then removes the pod from the Service's ready endpoints.

Since the deployment has only one replica, this could leave the backend Service without any available endpoints, resulting in a temporary application outage even though the Java process is still running.

The liveness probe uses `/healthz`, which does not check the database. Therefore, a database failure does not trigger a container restart. This is intended: restarting the API cannot fix the database.

`/readyz` takes a connection from the Hikari pool. When the database is down, Hikari waits up to its `connectionTimeout` (30 s by default) for a connection,
so the probe fails on the 3-second Kubernetes timeout (`context deadline exceeded` in the Pod events) instead of getting a `503`. The effect is the same: the Pod becomes `NotReady`.

**Conclusion:** Including the database in the readiness check turns a database interruption longer than about 30 seconds (3 failed probes, 10 s apart) into an outage of the whole backend, because there is only one replica.
Shorter interruptions do not reach the failure threshold. Without the database the API could not answer most requests anyway, so taking it out of the Service mainly changes the error the user sees (no endpoint instead of a `500`).

### Observability Gaps Requiring Logs

The Grafana dashboard provides an overview of application health, database availability, HTTP performance, and resource usage. However, metrics alone cannot explain the exact causes of incidents.

The following questions require additional information from application or infrastructure logs:

1. **What caused an HTTP request to fail?**  
   The HTTP error rate panel shows when errors increase, but it does not identify the affected endpoints, exception messages, or stack traces. Application logs are needed to investigate the underlying cause.

2. **Why did the application become unavailable?**  
   The Application Status panel indicates whether the application is UP or DOWN, but it does not explain whether the problem was caused by a database connection failure, an application exception, or another dependency.

3. **Why did a database operation fail?**  
   The Database Status panel shows database availability, but it does not reveal specific SQL errors, connection timeouts, failed transactions, or authentication problems.

4. **What caused a sudden increase in response time?**  
   The HTTP Latency panel shows changes in average response time, but it cannot identify slow database queries, blocked operations, or specific requests responsible for the slowdown.

5. **Why did a container restart or fail to start?**  
   CPU and memory metrics can help identify resource pressure, but they do not provide the exact reason for a container failure. Kubernetes events and container logs are needed to investigate startup errors, crashes, and failed health checks.

**Conclusion:** The dashboard is useful for detecting abnormal behavior and identifying affected components, but logs are necessary for root cause analysis. Combining metrics with application logs, Kubernetes events, and container logs would improve incident investigation and troubleshooting.
