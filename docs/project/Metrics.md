# OpenTelemetry Metrics

This section documents the custom metrics instrumentation implemented in the reddit-api backend module using OpenTelemetry. 
## Metrics Overview & Descriptions

We implemented three core metric types to monitor both system-level performance and business events:

### http.server.requests.total (Counter):

**Measures**: The total cumulative number of HTTP requests processed by the backend API. <br>
**Why Counter**: Request counts are monotonically increasing over time and are therefore best to be shown as counter.

### http.server.active_requests (Gauge):

**Measures**: The exact number of HTTP requests currently active. <br>
**Why Gauge**: Because concurrent active requests can both increase (on request start) and decrease (on request finish), a gauge is required.

### http.server.request.duration (Histogram):

**Measures**: The distribution of HTTP request processing durations in seconds. <br>
**Why Histogram**: To analyze latency distributions across requests rather than just averages, histograms aggregate values into configurable time buckets.

### reddit.votes.cast (Counter):

**Measures**: The total number of upvotes and downvotes successfully cast by users on posts. <br>
**Why Counter**: Represents a distinct business event that accumulates over time.

### app_deployments_total (Counter):

**Measures**: The total number of successful deployments or application container startups.<br>
**Why Counter**: Deployment counts increase over time with each new release cycle.

### app_commit_timestamp_seconds (Gauge):

**Measures**: The Unix epoch timestamp of the underlying Git commit associated with the running build.<br>
**Why Gauge**: Represents a point-in-time reference value reflecting the exact age of the deployed code, acting as the baseline to calculate DORA Lead Time for Changes (time() - app_commit_timestamp_seconds).


## Label Hygiene & Cardinality Protection

To strictly comply with Prometheus and OpenTelemetry best practices, preventing high-cardinality issues that can inflate memory usage and degrade scraping performance, our implementation enforces strict label boundaries:
   
**http.server.requests.total & http.server.request.duration**:
* method: HTTP method (GET, POST, etc.).
* route: The sanitized Spring routing template (e.g., /api/v1/posts/{id}) rather than raw URLs with dynamic IDs.
* status: HTTP response status code as a string (200, 400, 404, 500, etc.).

**http.server.active_requests**:
* method: HTTP method (GET, POST, etc.).

**reddit.votes.cast**:
* direction: Strictly bounded to two fixed values: "up" or "down".

**app_deployments_total & app_commit_timestamp_seconds**:
* version: The application version or git commit hash linked to the deployment build.

## Port & Security Configuration
**Port**: The metrics are exposed on a dedicated HTTP server running on port 9464 via the OpenTelemetry Prometheus Exporter (PrometheusHttpServer).

**Protection / Access Control**:
* The /metrics endpoint is isolated on port 9464, keeping it separate from the main business API port 8081.
* In production and containerized environments, access can be restricted at the network/firewall level 

## Excerpt from /metrics Output

```text

# HELP http_server_active_requests Number of currently active HTTP requests
# TYPE http_server_active_requests gauge
http_server_active_requests{method="GET",otel_scope_name="reddit-api"} 0.0

# HELP http_server_request_duration_seconds HTTP request duration in seconds
# TYPE http_server_request_duration_seconds histogram
http_server_request_duration_seconds_bucket{method="GET",otel_scope_name="reddit-api",route="/api/v1/posts",status="200",le="0.0"} 0
http_server_request_duration_seconds_bucket{method="GET",otel_scope_name="reddit-api",route="/api/v1/posts",status="200",le="5.0"} 2
http_server_request_duration_seconds_bucket{method="GET",otel_scope_name="reddit-api",route="/api/v1/posts",status="200",le="+Inf"} 2
http_server_request_duration_seconds_count{method="GET",otel_scope_name="reddit-api",route="/api/v1/posts",status="200"} 2
http_server_request_duration_seconds_sum{method="GET",otel_scope_name="reddit-api",route="/api/v1/posts",status="200"} 0.9968757

# HELP http_server_requests_total Total number of HTTP requests
# TYPE http_server_requests_total counter
http_server_requests_total{method="GET",otel_scope_name="reddit-api",route="/api/v1/posts",status="200"} 2.0

# HELP reddit_votes_cast Total number of votes cast
# TYPE reddit_votes_cast counter
reddit_votes_cast_total{direction="up",otel_scope_name="reddit-api"} 1.0
reddit_votes_cast_total{direction="down",otel_scope_name="reddit-api"} 1.0

# HELP target_info Target metadata
# TYPE target_info gauge
target_info{service_name="unknown_service:java",telemetry_sdk_language="java",telemetry_sdk_name="opentelemetry",telemetry_sdk_version="1.62.0"} 1
```
