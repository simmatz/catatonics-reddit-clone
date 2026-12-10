# Service Level Objectives

## Service Level Indicators and Objectives

| SLI | Definition | SLO target | Measurement window |
|---|---|---|---|
| Availability | Percentage of measured HTTP requests that do not result in a server-side error (5xx). | ≥ 99.9% | 7 days |
| Latency | Percentage of measured HTTP requests completed within 500 milliseconds. | ≥ 95% | 7 days |

These indicators were selected because users expect the application to be both available and responsive when browsing posts, creating content and interacting with other application features.

### Availability

The availability SLI measures the proportion of HTTP requests that do not result in server-side errors.

The metric used is `http_server_requests_total`.

**PromQL query:**

```promql
100 * (
  1 -
  (
    (
      sum(increase(http_server_requests_total{
        namespace="ns-catatonics-prod",
        app="reddit-api",
        status=~"5.."
      }[7d])) or vector(0)
    )
    /
    sum(increase(http_server_requests_total{
      namespace="ns-catatonics-prod",
      app="reddit-api"
    }[7d]))
  )
)
```

HTTP 4xx responses are not considered availability failures because they can result from invalid user input, missing authentication or other client-side issues. HTTP 5xx responses are considered failures because they indicate that the server could not successfully process a request.

The selected SLO is **99.9% availability over seven days**.

A lower target, such as 99%, would allow approximately 100.8 minutes of equivalent downtime per week, which would be too permissive for a production environment with multiple application and database replicas.

A higher target, such as 99.99%, would allow only approximately one minute of equivalent downtime per week. This would be difficult to justify at the current stage of the project, particularly considering planned deployments, database failover and chaos engineering experiments.

The 99.9% target provides a challenging but reasonable initial objective for evaluating production resilience. It is not a guarantee that the current implementation already meets this objective.

**Measurement limitation:** This is a request-based availability indicator rather than an external uptime measurement. Requests that fail before reaching the API, including ingress failures, connection failures and periods without ready endpoints, may not be recorded by the application metric.

### Latency

The latency SLI measures the proportion of HTTP requests completed within 500 milliseconds.

The metric used is `http_server_request_duration_seconds_bucket`.

The existing histogram contains a bucket with the boundary `le="0.5"`, allowing the proportion of requests completed within 500 milliseconds to be calculated directly.

**PromQL query:**

```promql
100 *
sum(increase(http_server_request_duration_seconds_bucket{
  namespace="ns-catatonics-prod",
  app="reddit-api",
  le="0.5"
}[7d]))
/
sum(increase(http_server_request_duration_seconds_bucket{
  namespace="ns-catatonics-prod",
  app="reddit-api",
  le="+Inf"
}[7d]))
```

The selected SLO is that **at least 95% of measured HTTP requests must complete within 500 milliseconds over seven days**.

A 500-millisecond response time provides a reasonable initial target for an interactive web application while allowing some variation in database operations and application workload.

A stricter latency threshold, such as 100 milliseconds, could be difficult to maintain during concurrent requests, deployments and database failover. A more permissive threshold, such as one or two seconds, could allow noticeable performance degradation without violating the objective.

Similarly, requiring 99% or 100% of requests to meet the latency threshold would leave less tolerance for occasional slow operations before the application's performance under load has been fully evaluated.

A lower target, such as 90%, would allow too many requests to exceed 500 milliseconds without violating the objective.

The selected target should be revisited after the Phase 4 load tests and chaos engineering experiments.

This indicator measures API response time rather than complete browser page-load time. It includes all HTTP requests recorded by the selected histogram, regardless of response status.

## Initial Production Measurements

Initial measurements were collected from the production Grafana dashboard during the preparation for Week 14.

| Metric | Observed value |
|---|---:|
| Total HTTP requests | 29,544 |
| HTTP 5xx responses | 63 |
| Requests recorded by the latency histogram | 29,552 |
| Availability SLI | 99.782% |
| Latency SLI | 99.536% |

The measurements were collected at slightly different times while production traffic continued. Therefore, the displayed SLI percentages and individual request counts do not represent an identical evaluation timestamp.

The availability SLI was below the selected 99.9% objective, while the latency SLI exceeded the selected 95% objective.

The production traffic graph showed that monitoring data was available from approximately the evening of 8 December 2026. At the time of measurement, approximately 2.2 days of production monitoring history were available.

Consequently, these measurements represent preliminary observations rather than a complete seven-day evaluation.

The SLI queries use a seven-day window and will automatically include the complete measurement period once sufficient monitoring history becomes available.

## Error Budget

An error budget defines the amount of unsuccessful or slow requests permitted by an SLO during its measurement window.

The duration of the selected measurement window is:

```text
7 days × 24 hours × 60 minutes = 10,080 minutes
```

The general error budget calculation is:

```text
Error budget fraction = 1 - SLO target
Request error budget = Total requests × Error budget fraction
Equivalent time budget = Window duration × Error budget fraction
```

### Estimated Weekly Traffic

Approximately 29,544 HTTP requests were recorded during the initial observation period of approximately 2.2 days.

Assuming the average request rate remains similar, the estimated weekly traffic is:

```text
29,544 / 2.2 × 7 ≈ 94,000 requests per week
```

For the following calculations, the estimated weekly traffic is rounded to approximately 94,000 requests.

This is a prediction rather than a measured weekly total. The observed traffic rate recently increased from approximately 0.15 to 0.30 requests per second, meaning that future weekly traffic may differ significantly from this estimate.

### Availability Error Budget

The availability SLO is 99.9%, allowing 0.1% of measured requests to result in server-side errors.

**Weekly request budget:**

```text
94,000 × 0.001 = 94 failed requests
```

**Equivalent weekly downtime budget:**

```text
10,080 × 0.001 = 10.08 minutes
```

This corresponds to approximately 10 minutes and 5 seconds of equivalent downtime per week.

During the initial observation period, 63 server-side errors were recorded out of 29,544 HTTP requests.

The error budget corresponding to the observed request volume is:

```text
29,544 × 0.001 = 29.544 failed requests
```

The proportion of this request budget consumed is:

```text
63 / 29.544 × 100 ≈ 213.2%
```

The initial request-based availability error budget has therefore already been exceeded.

This does not represent a completed seven-day SLO evaluation because the production environment has not yet collected a full week of monitoring data.

### Latency Error Budget

The latency SLO requires 95% of measured requests to complete within 500 milliseconds. Therefore, up to 5% of measured requests may exceed this threshold.

**Weekly slow-request budget:**

```text
94,000 × 0.05 = 4,700 slow requests
```

**Equivalent weekly time budget:**

```text
10,080 × 0.05 = 504 minutes
```

This corresponds to 8 hours and 24 minutes of equivalent performance degradation under the assumption that all requests during the affected period exceed the latency threshold.

The initial latency SLI of 99.536% indicates that approximately 0.464% of measured requests exceeded the threshold.

The approximate proportion of the latency error budget consumed is:

```text
0.464 / 5 × 100 = 9.28%
```

The latency SLI is currently within the selected objective.

### Assumptions and Limitations

The error budget calculations are based on the following assumptions:

- The estimated weekly request volume is representative of future production traffic.
- Traffic is assumed to be distributed approximately uniformly when converting request-based error budgets into equivalent time budgets.
- A complete outage is assumed to affect all requests during the affected period.
- A complete latency degradation period is assumed to cause all requests during that period to exceed 500 milliseconds.
- Application metrics do not necessarily capture requests that fail before reaching the API.
- The current metrics are not filtered to exclude health checks or other automated requests. Consequently, the measured traffic may not consist exclusively of real user requests.
- The available production monitoring history is shorter than seven days.
- Counter-based request totals are estimates calculated using `increase()`.

The calculated time budgets must therefore be interpreted as equivalent time budgets rather than directly measured service downtime.

## Expected Error Budget Consumption During Phase 4

The estimated average request rate based on the projected weekly traffic is:

```
94,000 / 10,080 ≈ 9.33 requests per minute
```

The following estimates use this average request rate.

| Activity | Expected impact | Estimated affected duration | Estimated affected requests |
|---|---|---|---:|
| Rolling deployments | Temporary request failures or increased response time during Pod replacement. | 0–10 seconds per deployment | 0–2 |
| Database failover | Temporary database connection failures and increased response time while a new primary becomes available. | 10–60 seconds per event | 2–10 |
| Chaos engineering | Temporary disruption caused by unexpected Pod termination and replacement. | 0–30 seconds per event | 0–5 |
| Load testing | Increased response time, resource saturation and potentially failed requests. | 1–5 minutes per test | 9–47 at the estimated baseline traffic rate |

These estimates are predictions rather than verified production test results. They assume that all requests during the affected interval fail or exceed the latency threshold. Actual error budget consumption may be lower if the application continues serving requests successfully, or higher if traffic increases during load testing.

The Phase 3 database failure injection demonstrated that database unavailability can significantly increase HTTP errors and response times. However, production now uses multiple application replicas and a two-instance PostgreSQL cluster. Actual error budget consumption will be evaluated during the Phase 4 experiments.

## Relationship to Phase 3 Observability Gap Analysis

The Phase 3 observability gap analysis identified several incident investigation questions and limitations of the existing monitoring setup.

The selected SLOs build on the existing HTTP traffic, error-rate and latency metrics.

### Incident Investigation Questions

| Incident question | Relevant SLI or monitoring panel | Contribution |
|---|---|---|
| Is the backend application running and available? | Availability SLI; Application Status; Ready Replicas per Component | Shows measured request success and component readiness. |
| Is the PostgreSQL database available? | Database Health; Availability SLI | Shows database Pod readiness and the possible impact of database failures on API requests. |
| Has application response time increased, particularly p95 latency? | Latency SLI; API latency p95 | Shows whether response times have increased and whether the latency objective is being met. |
| Are HTTP errors increasing? | Availability SLI; HTTP Errors – Error Rate | Shows server-side request failures and their impact on the availability objective. |
| Has HTTP traffic increased or decreased unexpectedly? | HTTP Traffic – Request Rate | Provides context for interpreting SLI results and error budget consumption. |

The SLOs quantify the user-facing impact of incidents but do not independently identify their root causes.

The Phase 3 analysis also identified five questions requiring additional investigation through logs and Kubernetes events.

| Root cause question | Relevant indicator | Additional investigation |
|---|---|---|
| What caused an HTTP request to fail? | Availability SLI | Application logs and exceptions. |
| Why did the application become unavailable? | Availability SLI | Kubernetes events, readiness status and application logs. |
| Why did a database operation fail? | Availability and Latency SLIs | PostgreSQL logs and database diagnostics. |
| What caused increased response time? | Latency SLI | Request logs, database diagnostics and resource metrics. |
| Why did a container restart or fail to start? | Availability and Latency SLIs; Pod Restarts | Kubernetes events and container logs. |

## Production Dashboard

Both SLIs were added to the **Catatonics – Production Monitoring** Grafana dashboard using Stat visualizations.

| Panel | Measurement window | SLO threshold |
|---|---|---:|
| Availability SLI (7d) | Rolling seven days | 99.9% |
| Latency SLI (7d) | Rolling seven days | 95% |

Both panels use absolute thresholds:

- Green indicates that the measured SLI meets or exceeds the SLO target.
- Red indicates that the measured SLI is below the SLO target.

The Database Health panel uses PostgreSQL Pod readiness as a proxy for database health rather than directly measuring database connectivity or replication health.

## Tested and Predicted Results

| Claim | Status |
|---|---|
| HTTP request counters are available in production. | Tested |
| The latency histogram contains a 500-millisecond bucket. | Tested |
| Both SLI queries return values in Grafana. | Tested |
| SLO thresholds correctly visualize the current SLI status. | Tested |
| The HTTP error-rate panel displays 0% when traffic is present and no matching errors occur. | Observed |
| Pod restart and ready replica metrics are available. | Tested |
| Both PostgreSQL Pods were ready during dashboard configuration. | Observed |
| Database unavailability can increase HTTP errors and latency. | Tested in Phase 3 |
| Weekly production traffic will be approximately 94,000 requests. | Predicted |
| Rolling deployments will consume little or no availability error budget. | Predicted |
| Production database failover will cause only temporary disruption. | Predicted |
| Losing one application Pod will not cause a complete service outage. | Predicted in this analysis |
| Load testing will primarily consume the latency error budget. | Predicted |
| Both SLOs will be met over a complete seven-day period. | Not yet verified |

The SLO targets and error budget estimates will be revisited during the Week 15 game day.


The objectives and error budget estimates will be revisited during the Week 15 game day using the actual observed production behavior.