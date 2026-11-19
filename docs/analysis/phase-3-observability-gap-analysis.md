## Observability Gap Analysis

### Incident Investigation Questions and Dashboard Coverage

| Incident question | Answered by dashboard? | Dashboard panel | Detection time |
|---|---|---|---|
| Is the backend application running and available? | Yes, basic availability is displayed. | Application Status | After the next metric collection and dashboard refresh. |
| Is the PostgreSQL database available? | Yes, database availability is displayed. | Database Status | After the next metric collection and dashboard refresh. |
| Has application response time increased, particularly p95 latency? | Yes, average and p95 response times are visualized. | HTTP Latency – Average Response Time; API latency p95 | Depends on scrape frequency, query window and dashboard refresh. |
| Are HTTP errors increasing? | Yes. The error-rate panel displayed increased errors during the database failure injection, although it previously showed "No data" during normal operation. | HTTP Errors – Error Rate | Approximately 15 seconds plus dashboard refresh and query-window effects. | HTTP Errors – Error Rate | Cannot be reliably determined until the panel returns valid results. |
| Has HTTP traffic increased or decreased unexpectedly? | Yes, incoming request traffic is displayed in requests per second. | HTTP Traffic – Request Rate | Depends on scrape frequency, query window and dashboard refresh. |
| Are CPU and memory usage approaching resource limits? | Partially. Resource usage is visible, but configured limits are not displayed alongside it. | Application Pods – CPU Usage; Application Pods – Memory Usage | After the next metric collection and dashboard refresh. |
| Which application components and versions are deployed? | Partially. The dashboard displays components, replica counts and container images, but version information is not presented in a particularly readable format. | Stack State – Replicas and Images | Depends on Kubernetes state metric collection and dashboard refresh. |
| How many posts currently exist? | Yes, the dashboard displays the current number of posts. | Existing posts | Depends on business metric collection and dashboard refresh. |
| Are the persistent storage volumes running out of space? | No. Longhorn PVC disk usage is not visualized. | No dedicated panel | Not detectable from the current dashboard. |

**Detection time note:** The course VictoriaMetrics monitoring infrastructure uses a 15-second scrape interval. Therefore, new metric values are typically collected within approximately 15 seconds. However, the actual detection time also depends on the Grafana dashboard refresh interval and PromQL query windows, such as `[5m]` in `rate()`. Detection within exactly 15 seconds is not guaranteed.

### Latency Histogram Configuration

Until 2026-11-18, the latency histogram used OpenTelemetry default bucket boundaries that were unsuitable for request durations recorded in seconds.

The previous buckets caused the p95 calculation to produce misleading values because requests were concentrated in a very broad bucket.

The histogram boundaries were changed to cover durations from approximately 0.005 to 10 seconds, providing more appropriate resolution for HTTP latency measurements.

The updated Grafana dashboard now displays p95 latency values in milliseconds.

### Dashboard Findings

The **Catatonics – Kubernetes Monitoring** dashboard provides visibility into application availability, database availability, HTTP performance, resource consumption, deployment state and business activity.

During the observed period:

- The Application Status and Database Status panels both displayed **UP**.
- The Stack State panel displayed deployed components, replica counts and container image versions.
- The HTTP Traffic panel displayed a request rate of approximately **0.15 requests per second**.
- The average HTTP response time varied approximately between **0.75 and 0.90 milliseconds**.
- The API p95 latency panel displayed values around **4.75–4.85 milliseconds**.
- The CPU and memory panels displayed resource consumption for `reddit-api` and `reddit-app`.
- The Existing posts business metric displayed **4 posts**.
- The HTTP Errors panel displayed **No data**, so the current dashboard did not provide a reliable error-rate measurement.

These observations are based on the Grafana dashboard screenshots and represent a limited observation period rather than long-term performance measurements.

### Identified Observability Gaps

**1. HTTP error visibility**

Although an HTTP Errors – Error Rate panel exists, it currently displays "No data".

This should be investigated to determine whether the problem is caused by the PromQL query, missing error series or the absence of matching observations.

A working error-rate visualization should distinguish zero errors from missing monitoring data.

**2. Resource saturation visibility**

The dashboard displays CPU usage in cores and memory usage in MiB.

However, these values are not directly compared with Kubernetes resource limits. This makes it difficult to determine how close a component is to CPU throttling or an out-of-memory condition.

Adding resource usage percentages relative to configured limits would improve saturation monitoring.

**3. Deployment and version visibility**

The Stack State – Replicas and Images table displays deployed components, replica counts and container images.

However, long image names make version information difficult to read. The image tags contain commit identifiers, but these are not clearly separated into a concise version column.

The application also exposes build-related metrics, including `app.build.info` and `app_commit_timestamp_seconds`, which could improve deployment identification.

**4. Persistent storage monitoring**

The dashboard does not display disk usage for the Longhorn persistent volumes used by PostgreSQL and Silo.

Relevant PVCs include:

- `postgres-data-reddit-db-0`
- `postgres-data-reddit-keycloak-db-0`
- `silo-data-silo-0`

Without storage utilization monitoring, a volume could approach full capacity without an early warning from the dashboard.

Adding PVC used-space, capacity and utilization panels would improve storage monitoring.

**5. Root cause visibility**

The dashboard shows symptoms such as increased latency, resource consumption and unavailable components, but it does not explain their exact causes.

Application logs, database logs, Kubernetes events and container logs are still required for detailed incident investigation.

### Failure Injection Test

A failure injection test was performed by temporarily scaling the `reddit-db` StatefulSet to zero replicas in the team's Kubernetes namespace.

The purpose was to observe how a database outage affects application availability, Kubernetes readiness and liveness behavior, and Grafana monitoring.

**Kubernetes observations**

The following changes were observed using `kubectl get pods -w`:

| Observation | Actual result |
|---|---|
| PostgreSQL Pod | `reddit-db-0` transitioned from `1/1 Running` through `Terminating` to `0/1 Completed`. |
| API readiness | `reddit-api` changed from `1/1 Running` to `0/1 Running`. |
| API container status | Remained `Running` throughout the observed outage. |
| API container restarts | Remained at `0`. |
| Database recovery | `reddit-db-0` returned to `1/1 Running`. |
| API recovery | `reddit-api` returned to `1/1 Running`. |
| Recovery duration | Not measured precisely because the output did not contain timestamps. |

**Grafana observations**

| Metric | Observed result |
|---|---|
| Database Status | DOWN |
| Application Status | DOWN |
| HTTP error rate | Increased to approximately 48%. |
| HTTP request rate | Increased from approximately 0.15 to 0.24 requests per second. |
| Average HTTP response time | Increased to approximately 12–14 seconds. |
| API p95 latency | Increased to approximately 10 seconds. |
| Existing posts | Remained at 4. |

**Readiness and liveness behavior**

When PostgreSQL became unavailable, the API Pod changed from `1/1 Running` to `0/1 Running`. This is consistent with the database-dependent `/readyz` readiness check failing.

The API container remained running and its restart count stayed at zero. This is consistent with the `/healthz` liveness check remaining independent of database availability, although individual probe responses were not captured.

After PostgreSQL was restored, both the database and API Pods returned to `1/1 Running`.

**Conclusion**

The failure injection demonstrated that a database outage can make the single API replica NotReady without restarting the application container.

As the Deployment has only one replica, losing readiness can leave the backend Service without available endpoints, resulting in an application outage.

Grafana successfully reflected the disruption through component health indicators, increased HTTP errors and increased response latency.

The application recovered after database availability was restored, without an API container restart.

### Readiness Probe and Database Dependency Analysis

The `reddit-api` Deployment uses custom health endpoints implemented in `HealthController`.

| Probe | Endpoint | Configuration | Purpose |
|---|---|---|---|
| Startup | `/healthz` | Every 10 seconds, up to 30 failures | Checks whether the application responds |
| Readiness | `/readyz` | Every 10 seconds, 3-second timeout | Checks database connectivity |
| Liveness | `/healthz` | Every 20 seconds | Checks whether the application process responds |

The Actuator readiness group (`readinessState,db`) is also configured in `application.yml`, but the Kubernetes readiness probe uses the custom `/readyz` endpoint.

If PostgreSQL becomes unavailable, the readiness probe may fail repeatedly. After the configured failure threshold is reached, Kubernetes marks the API Pod as NotReady and removes it from the Service's ready endpoints.

Because the API Deployment has only one replica, this can leave the backend Service without any ready endpoints, causing an application outage.

The liveness probe does not depend on database connectivity. Therefore, a database failure should not automatically restart the API container.

This separation is intentional because restarting the application cannot resolve an unavailable database.

The readiness endpoint obtains a database connection through HikariCP. If the database is unavailable, acquiring a connection may take longer than the Kubernetes readiness probe's three-second timeout.

In that situation, Kubernetes can record a probe timeout instead of receiving an HTTP 503 response.

**Conclusion:** The database is a critical dependency of API readiness. A sufficiently long database outage can cause the single API replica to become NotReady, leaving the backend without available Service endpoints.

### Observability Gaps Requiring Logs

The dashboard is useful for detecting abnormal behavior, but metrics alone cannot explain the exact causes of incidents.

The following questions require additional investigation:

1. **What caused an HTTP request to fail?** Application logs are needed to identify exceptions, affected endpoints and stack traces.
2. **Why did the application become unavailable?** Kubernetes events and application logs help distinguish dependency failures from application crashes.
3. **Why did a database operation fail?** PostgreSQL logs can reveal SQL errors, authentication failures, connection timeouts and transaction problems.
4. **What caused increased response time?** Request logs and database diagnostics can help identify slow queries and blocked operations.
5. **Why did a container restart or fail to start?** Kubernetes events and container logs reveal crash reasons, probe failures and resource-related terminations.