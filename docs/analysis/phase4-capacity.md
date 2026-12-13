# Capacity and Load Analysis

## Breaking point prediction

**Status: Predicted (retrospective estimate)**

The staging environment used two backend replicas during the stepped load test. Each backend replica had the following resource configuration:

| Resource | Request | Limit |
|---|---:|---:|
| CPU | 100m | 400m |
| Memory | 512 MiB | 768 MiB |

At the highest tested load of 50 RPS, the backend remained responsive. The highest observed backend CPU usage during the monitoring window was 78.2 mCPU per pod, while peak memory usage was approximately 420 MiB.

Assuming approximately balanced traffic distribution, each backend replica handled around 22.5 backend requests per second, excluding the frontend portion of the workload.

A simplified linear CPU extrapolation gives:

```text
22.5 × (400 / 78.2) ≈ 115 backend RPS per replica
```

Based on this calculation, the estimated CPU saturation point is approximately 115 backend RPS per replica. This is a theoretical estimate rather than a measured breaking point. This extrapolation assumes that the observed peak CPU usage is representative of the highest tested load and that CPU usage scales approximately linearly with throughput.

The actual breaking point could occur earlier due to CPU throttling, database connection pool saturation, object storage latency or increased request concurrency.

CPU capacity is a potential per-replica constraint, while PostgreSQL and Silo represent shared dependencies that may limit horizontal scaling.

This prediction was developed retrospectively using the initial staging test measurements. It was not established before the test.

## Stepped load test and knee point

**Status: Tested**

The stepped load test was conducted against staging on 12 December 2026 using k6 and a ramping arrival-rate executor.

- Test duration: approximately 250 seconds.
- Backend replicas: 2.
- Frontend replicas: 2.
- Maximum target load: 50 RPS.
- Maximum configured virtual users: 50.
- Workload: public feed, post details, vote counts, post images and frontend requests.

Each load level consisted of a 5-second ramp followed by a 45-second steady-load period.

### Results by load level

| Target RPS | Actual RPS | Requests | Avg (ms) | p95 (ms) | p99 (ms) | Max (ms) | Failed | Slow (>500 ms) |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 10 | 10.00 | 450 | 41.85 | 92.99 | 115.63 | 148.46 | 0 | 0 |
| 20 | 20.02 | 901 | 49.58 | 95.91 | 383.66 | 1352.34 | 0 | 6 |
| 30 | 30.00 | 1350 | 37.21 | 86.44 | 112.66 | 305.31 | 0 | 0 |
| 40 | 40.00 | 1800 | 38.87 | 87.52 | 116.73 | 292.94 | 0 | 0 |
| 50 | 49.71 | 2237 | 39.27 | 88.50 | 130.46 | 210.35 | 0 | 0 |

The results were calculated from the raw k6 JSON metrics using approximate 45-second steady-load windows. Ramp-up periods and the setup request were excluded. Percentiles were calculated using the nearest-rank method.

### Overall test results

| Metric | Result |
|---|---:|
| Workload requests | 7387 |
| Total HTTP requests including setup | 7388 |
| Failed requests | 0 |
| Dropped iterations | 0 |
| Average latency | 40.05 ms |
| p95 latency | 89.07 ms |
| p99 latency | 135.86 ms |
| Maximum latency | 1352.34 ms |
| Requests exceeding 500 ms | 6 |
| SLO thresholds | Passed |

### Knee point identification

No sustained performance knee was observed within the tested range.

A temporary latency spike occurred at 20 RPS. However, latency returned to normal at subsequent load levels, and no requests failed.

At 50 RPS, the system maintained approximately the requested throughput with a p95 latency of 88.50 ms, substantially below the 500 ms latency objective.

The results are consistent with the estimated remaining CPU capacity, but they do not validate the predicted single-replica breaking point because the test used two backend replicas.

Higher loads were not tested because the course rules restrict load testing to a maximum of 50 RPS.

## Bottleneck investigation

**Status: Partially tested – trace-based confirmation pending**

The raw k6 metrics were grouped by endpoint to identify potential sources of latency.

| Endpoint | Requests | Avg (ms) | p95 (ms) | Max (ms) | Slow (>500 ms) |
|---|---:|---:|---:|---:|---:|
| Feed | 2920 | 35.55 | 52.99 | 535.48 | 1 |
| Post details | 1857 | 33.83 | 50.44 | 489.04 | 0 |
| Vote count | 1116 | 32.82 | 50.02 | 583.51 | 1 |
| Post image | 740 | 95.09 | 137.41 | 1352.34 | 4 |
| Frontend | 754 | 29.53 | 42.02 | 150.08 | 0 |

The image endpoint accounted for approximately 10% of all workload requests but four of the six requests exceeding 500 ms.

All six slow requests completed during the same second, at 16:10:43 EET on 12 December 2026.

### Infrastructure observations

Grafana measurements around the latency spike showed:

- Sampled backend CPU usage increased but remained below the configured CPU limit.
- Backend CPU throttling reached 1.02% and 3.11% for the two replicas in the selected monitoring window.
- Memory usage remained stable.
- No pod restarts occurred.
- Ready replica counts remained stable.
- No HTTP errors were observed.
- Aggregated server-side p95 latency remained below 10 ms.

The monitoring window contained only two sampled data points, limiting the ability to identify the cause of the short-lived spike.

### Potential bottleneck

The image retrieval path is the primary candidate for further investigation because it consistently exhibited higher latency than the other endpoints.

Possible contributing factors include:

- Silo object storage request latency.
- Network or response transfer latency.
- Temporary backend resource contention.
- JVM garbage collection or CPU throttling.

Because feed and vote count requests also experienced delays during the same second, the image storage dependency cannot be confirmed as the sole cause.

### Trace-based verification

**Pending:** Capture and compare normal and slow request traces after distributed tracing is available. Identify which span contributes most to the increased latency and determine whether the delay originates from the backend, database, object storage or another component.

## Production spike and autoscaling

**Status: Pending**

A production spike test will be performed after autoscaling has been configured and deployed.

The test will follow the course load testing restrictions and measure:

- Initial and maximum replica counts.
- Scaling trigger and observed metric.
- Time from increased load to new replicas becoming Ready.
- Failed requests and requests exceeding 500 ms.
- Availability and latency error budget consumption.
- Scaling behaviour after the load decreases.

No production spike results are available yet.

## Deployment under load

**Status: Pending**

A constant arrival-rate test will be executed against production while a deployment involving actual pod replacement is performed through GitLab CI/CD.

The planned workload is 10 RPS for four minutes.

The objective is to complete the deployment without failed requests while maintaining acceptable latency.

The final analysis will report request failures, latency, rollout duration and the reason for any observed failures.

No production deployment-under-load results are available yet.

## Capacity estimate for twice the tested load

**Status: Predicted**

The highest tested workload was 50 RPS with two backend and two frontend replicas.

To estimate capacity at twice the tested load, a conservative linear scaling approach can be used:

| Component | Tested configuration (50 RPS) | Estimated configuration (100 RPS) |
|---|---:|---:|
| Backend replicas | 2 | 4 |
| Frontend replicas | 2 | 2 |

Four backend replicas would maintain approximately the same workload per replica as the tested configuration, assuming balanced request distribution.

Two frontend replicas are expected to remain sufficient because frontend CPU and memory usage were very low during the test.

This is a conservative capacity planning estimate, not a measured minimum replica requirement. The existing two backend replicas may also be capable of handling 100 RPS, given the observed CPU headroom.

Increasing backend replica counts does not automatically increase the capacity of shared dependencies.

PostgreSQL and Silo are potential system-wide constraints because additional backend replicas would increase concurrent requests to these services. The image retrieval path is particularly relevant due to its higher observed latency.

The actual limiting component cannot be confirmed without further testing and trace evidence.

A 100 RPS workload has not been tested because it exceeds the course load testing limit.

These estimates should be revisited after resource configuration changes and autoscaling measurements.

## Limitations

- The staging dataset contained only one public post.
- The workload consisted of read-only, unauthenticated requests.
- Authenticated operations, write-heavy workloads and messaging were not tested.
- The stepped test used two backend replicas rather than an isolated single replica.
- Infrastructure metrics were sampled and may not capture short-lived resource spikes.
- No sustained saturation point was reached within the permitted load range.
- The breaking point and doubled-load capacity estimates depend on simplified scaling assumptions.
- Production autoscaling, deployment under load and trace-based bottleneck confirmation remain pending.