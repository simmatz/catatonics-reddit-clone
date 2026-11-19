# Metrics Analysis

### What is the container port where metrics are being served from?

The `reddit-api` application exposes Prometheus-compatible metrics on **port 9464**, separately from the main application HTTP port (8081).

The metrics endpoint is `/metrics`, served by an OpenTelemetry Prometheus HTTP server configured in `OpenTelemetryConfig.java`.

### What metrics are collected and under what names?

The backend uses OpenTelemetry to collect HTTP request metrics and application metadata.

| Metric name in application code | Description |
|---|---|
| `http.server.requests.total` | Total number of HTTP requests |
| `http.server.active_requests` | Number of requests currently being processed |
| `http.server.request.duration` | HTTP request duration histogram |
| `app.deployments_total` | Application startup counter labeled by version |
| `app_commit_timestamp_seconds` | Git commit timestamp |
| `app.build.info` | Application build information |

HTTP request metrics include attributes such as request method, route and status code. The Prometheus exporter may normalize metric names when exposing them.

### How are metrics scraped? Describe the scrape annotations and monitoring workflow.

The Kubernetes `reddit-api` Deployment includes VictoriaMetrics scrape annotations:

```yaml
agent.victoriametrics.io/scrape: "true"
agent.victoriametrics.io/port: "9464"
agent.victoriametrics.io/path: "/metrics"
agent.victoriametrics.io/team: "catatonics"
```

The monitoring workflow is:

1. The backend records HTTP request and application metrics through OpenTelemetry.
2. The Prometheus exporter exposes these metrics on port 9464 at `/metrics`.
3. The monitoring agent discovers the annotated Kubernetes Pod and scrapes the metrics endpoint.
4. The collected data is made available through the monitoring backend.
5. Grafana queries the metrics data source and visualizes the results.

### How have you visualized important metrics in Grafana? Bring out important queries.

The **Catatonics – Kubernetes Monitoring** dashboard contains the following visualizations:

| Category | Grafana visualization |
|---|---|
| Stack state | Stack State – Replicas and Images |
| Component health | Application Status and Database Status |
| Traffic | HTTP Traffic – Request Rate |
| Latency | HTTP Latency – Average Response Time and API latency p95 |
| Errors | HTTP Errors – Error Rate |
| Saturation | Application Pods – CPU Usage and Memory Usage |
| Business metric | Existing posts |

The stack state table displays deployment names, replica counts and container images, including their versions or image tags.

Application and database health are displayed as status indicators. During the observed period, both were shown as `UP`. During the database failure injection, both changed to DOWN.

HTTP traffic is visualized in requests per second, while latency is displayed in milliseconds. CPU usage is displayed in CPU cores and memory usage in MiB.

The dashboard also contains a business metric showing the current number of posts. The observed value was four posts.

These visualizations provide an overview of the application's availability, performance, resource consumption and business activity.

#### Important PromQL Queries

**1. HTTP Traffic – Request Rate**

Measures the number of incoming HTTP requests per second using a five-minute rate window.

```promql
sum(
  rate(
    http_server_requests_total{
      namespace="ns-catatonics-staging",
      app="reddit-api"
    }[5m]
  )
)
```

**2. HTTP Errors – Error Rate**

Calculates the percentage of HTTP requests resulting in client errors (4xx) or server errors (5xx).

```promql
100 *
sum(
  rate(
    http_server_requests_total{
      namespace="ns-catatonics-staging",
      app="reddit-api",
      status=~"4..|5.."
    }[5m]
  )
)
/
clamp_min(
  sum(
    rate(
      http_server_requests_total{
        namespace="ns-catatonics-staging",
        app="reddit-api"
      }[5m]
    )
  ),
  0.000001
)
```

The `clamp_min()` function prevents division by zero when the request rate is zero.

**3. API Latency – p95**

Calculates the 95th percentile of HTTP request duration using histogram buckets over a five-minute window.

```promql
histogram_quantile(
  0.95,
  sum by (le) (
    rate(
      http_server_request_duration_seconds_bucket{
        namespace="ns-catatonics-staging"
      }[5m]
    )
  )
)
```

The query returns latency in seconds, which Grafana displays in milliseconds.

**4. Application Pods – CPU Usage**

Calculates CPU consumption for the `reddit-api` and `reddit-app` containers, grouped by application.

```promql
sum by (app) (
  label_replace(
    rate(
      container_cpu_usage_seconds_total{
        namespace="ns-catatonics-staging",
        pod=~"reddit-api-.*|reddit-app-.*",
        container!="",
        container!="POD"
      }[5m]
    ),
    "app",
    "$1",
    "pod",
    "^(reddit-api|reddit-app)-.*"
  )
)
```

CPU usage is displayed in CPU cores.

**5. Application Pods – Memory Usage**

Measures the memory working set of the `reddit-api` and `reddit-app` containers, grouped by application.

```promql
sum by (app) (
  label_replace(
    container_memory_working_set_bytes{
      namespace="ns-catatonics-staging",
      pod=~"reddit-api-.*|reddit-app-.*",
      container!="",
      container!="POD"
    },
    "app",
    "$1",
    "pod",
    "^(reddit-api|reddit-app)-.*"
  )
)
```

The query returns memory usage in bytes, which Grafana displays in MiB.

### Grafana dashboard URL

**Dashboard:** Catatonics – Kubernetes Monitoring

**URL:** https://monitoring.kubernetes.devops.cs.ut.ee/d/eat2dxn/catatonics-kubernetes-monitoring?orgId=51&from=now-15m&to=now&timezone=browser