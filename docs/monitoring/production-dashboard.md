# Production Dashboard

The production Grafana dashboard monitors the application and its supporting infrastructure in the `ns-catatonics-prod` namespace. It provides an overview of current service health, historical disruptions, application performance, resource utilisation, deployed versions and SLO compliance.

## What metrics does the production dashboard display?

| Category | Metrics and visualisations |
|---|---|
| Service health | Current status of Backend, Frontend, Keycloak, RabbitMQ, Silo and PostgreSQL |
| Service health history | Historical HEALTHY, DEGRADED and DOWN states for all six components |
| Availability | Seven-day availability SLI and remaining availability error budget |
| Latency | Seven-day latency SLI, remaining latency error budget, average HTTP latency and p95 API latency |
| Traffic | HTTP requests per second |
| Errors | Percentage of HTTP requests returning 5xx status codes |
| Resource saturation | CPU and memory usage relative to configured resource limits |
| Resource utilisation | Absolute CPU and memory usage of backend and frontend pods |
| Scaling | Desired, current and ready backend replica counts |
| Replica availability | Ready replica counts for critical components |
| Disruptions | Pod restarts and recent pod creations |
| Deployment versions | Running container image versions and ready or available replica counts |

The dashboard covers all four golden signals: traffic, errors, latency and saturation.

The following thresholds are configured to highlight potential problems:

| Metric | Warning | Critical |
|---|---:|---:|
| HTTP request rate | 30 RPS | 45 RPS |
| HTTP error rate (5xx) | 0.1% | 1% |
| Average HTTP latency | 250 ms | 500 ms |
| API latency p95 | 250 ms | 500 ms |
| CPU saturation | 80% | 90% |
| Memory saturation | 80% | 90% |

The traffic thresholds are operational warning levels rather than experimentally established capacity limits.

The SLI panels use the SLO targets defined in the [SLO document](../analysis/phase4-slo.md):

- Availability: at least 99.9% of backend HTTP requests do not return a 5xx response.
- Latency: at least 95% of backend HTTP requests complete within 500 ms.
- Evaluation window: rolling seven days.

The error budget panels display the percentage of the remaining budget. Negative values indicate that the corresponding error budget has been exceeded.

## How would you use this dashboard to diagnose issues?

The dashboard supports diagnosis by allowing multiple metrics to be correlated within the same time window.

| Scenario | Diagnostic approach |
|---|---|
| Service degradation or outage | Check the current service status panels and use Service Health History to identify the affected component and the time of degradation. |
| Chaos engineering disruption | Examine Recent Pod Creations, Pod Restarts and Ready Replicas per Component to identify pod replacements and monitor recovery. |
| Increased HTTP errors | Compare the HTTP error rate with service health, replica availability, pod restarts and resource saturation to identify potential causes. |
| Increased response latency | Compare average and p95 latency with request rate, CPU saturation and memory saturation to determine whether the issue correlates with increased load or resource pressure. |
| Resource exhaustion | Identify pods approaching CPU or memory limits and investigate whether resource configuration or additional replicas are required. |
| Autoscaling | Compare desired, current and ready backend replicas to observe scaling decisions and the time required for new replicas to become ready. |
| Deployment regression | Check Running Versions and correlate changes in application behaviour with pod creations, replica availability, errors and latency. |
| SLO violation | Examine the SLI and error budget panels to determine whether reliability objectives are being met and whether corrective action is required. |

### Practical example

During the production deployment-under-load test on 14 December 2026, the dashboard displayed an increase in HTTP errors, pod restarts, recent pod creations and temporary reductions in replica availability.

By comparing these panels, it was possible to identify the deployment period as a period of degraded service health. Kubernetes events and container logs were subsequently used to investigate the failures, revealing database connection failures during application startup and a temporary namespace memory quota constraint during the Keycloak rollout.

This demonstrates how the dashboard can be used to identify affected components, correlate symptoms and narrow down the investigation before examining detailed logs and events.

### Monitoring limitations

- Service health indicators represent Kubernetes replica availability rather than complete end-to-end functionality.
- Pod creation metrics show replacements and new replicas but do not distinguish between chaos engineering, deployments and autoscaling.
- Short disruptions may not be captured because infrastructure metrics are sampled periodically.
- Backend scaling visibility is implemented, but actual automatic scaling behaviour still requires validation after HPA or KEDA is configured.
- Detailed root cause analysis may require Kubernetes events, container logs or distributed traces.
