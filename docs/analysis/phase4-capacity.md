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

Based on the linear extrapolation, CPU saturation is the predicted first per-replica resource constraint for the tested workload. However, the observed CPU throttling indicates that short-lived CPU contention may occur before the average CPU usage reaches the configured limit.

PostgreSQL and Silo represent shared dependencies that may become bottlenecks before the predicted CPU saturation point is reached.

The prediction applies to the resource configuration used during the staging test. Backend resource limits were subsequently reduced, so the estimate should not be directly applied to the updated production configuration.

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

**Status: Tested – endpoint analysis and subsequent trace-based investigation**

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

### Trace-based investigation

Distributed tracing was subsequently deployed to both staging and production and tested on 15 December 2026.

The backend exports OpenTelemetry traces to VictoriaTraces, providing visibility into HTTP requests, database queries, Silo operations and custom application spans.

The following traces were inspected during tracing validation:

| Request | Observed spans | Trace ID |
|---|---|---|
| `GET /api/v1/posts` | Four SELECT spans for posts, votes, post images and subreddits | `815f2125a6c39e864c6ad265a29e96f9` |
| `GET /api/v1/posts/{postId}/image` | SELECT spans and S3 GetObject | `2fec39e09470f926a57658fe8d543f67` |
| `POST /api/v1/posts/{postId}/vote/up` | Custom cast-vote span with database operations | `4584a8a09fff04e60cc36e585b2e463b` |

The image request trace confirms that the image retrieval path includes both database operations and an external Silo request.

However, the S3 GetObject span ends when the response headers arrive. It does not include the complete image transfer to the client. Therefore, a short S3 span does not necessarily indicate that the entire image retrieval operation was fast.

### Slow request investigation

During subsequent tracing tests, a `GET /api/v1/posts` request following a backend pod startup took approximately 1.3 seconds.

The recorded SQL spans accounted for less than 40 ms of the total request duration, representing less than approximately 3.1% of the observed latency.

Most of the request duration was therefore outside the recorded database spans. This indicates that database query execution was not the dominant measured contributor to latency in this particular request.

Potential explanations include JVM warm-up, application initialization, Hibernate processing and other application operations that are not individually instrumented.

This observation is also consistent with the increased CPU saturation of newly created backend pods during the production autoscaling test.

The evidence suggests that application warm-up and uninstrumented backend processing are relevant performance risks during scaling and deployment. However, the precise operation responsible for the uninstrumented delay has not been confirmed.

Distributed tracing was not available during the original stepped load test on 12 December. Consequently, the exact cause of the six slow requests from that test cannot be retrospectively confirmed.

Further tracing evidence is available in [Distributed tracing](../architecture/tracing.md).

## Production spike and autoscaling

**Status: Tested – autoscaling demonstrated, dropped-iteration threshold not achieved**

Production autoscaling was configured using KEDA, which manages a Kubernetes HorizontalPodAutoscaler for the `reddit-api` deployment.

The autoscaler uses the incoming HTTP request rate measured by Traefik rather than CPU utilisation.

### Autoscaling configuration

| Parameter | Value |
|---|---|
| Environment | Production |
| Scaled deployment | `reddit-api` |
| Autoscaler | KEDA with HPA |
| HPA name | `keda-hpa-reddit-api` |
| Minimum replicas | 2 |
| Maximum replicas | 5 |
| Scaling target | 10 backend RPS per replica |
| Metric evaluation window | 1 minute |
| KEDA polling interval | 30 seconds |
| Downscale stabilization window | 5 minutes |

The expected replica count is calculated by dividing the observed backend request rate by the configured target of 10 RPS per replica, rounding up and applying the configured minimum and maximum replica counts.

The threshold was intentionally selected to demonstrate autoscaling within the course load testing restrictions. It does not represent the measured maximum capacity of an individual backend replica.

### Production autoscaling test

The production autoscaling test was conducted on 16 December 2026 using `loadtest/autoscaling.js`.

The test used the shared read-only workload and remained within the course restrictions.

| Stage | Target rate | Duration | Expected backend replicas |
|---|---:|---:|---:|
| 1 | 25 RPS | 20s ramp + 100s hold | 3 |
| 2 | 50 RPS | 20s ramp + 140s hold | 5 |

The total planned load duration was 4 minutes and 40 seconds, with a maximum of 50 virtual users.

Approximately 90% of the workload requests were directed to the backend.

### Observed scaling behaviour

All times are in EET (UTC+2).

| Time | Observation |
|---|---|
| 15:08:05 | Test started, ramping towards 25 RPS |
| 15:09:12 | HPA increased desired replicas to 3 |
| 15:10:07 | Third backend replica became Ready |
| 15:10:10 | HPA increased desired replicas to 4 |
| 15:11:13 | Fourth backend replica became Ready |
| 15:11:25 | HPA increased desired replicas to 5 |
| Approximately 15:12:30 | Fifth backend replica became Ready |
| 15:12:46 | Test ended |
| 15:15:11 | Chaos Mesh killed one backend pod, which was subsequently replaced |
| 15:16:56 | HPA reduced desired replicas to 4 |
| 15:17:11 | HPA reduced desired replicas to 3 |
| 15:17:41 | HPA reduced desired replicas to 2 |

The observed scaling sequence was:

`2 → 3 → 4 → 5 → 4 → 3 → 2`

The first scaling decision occurred 67 seconds after the test started. The third replica became Ready 55 seconds after the scaling decision, approximately two minutes after the beginning of the test.

The fourth replica required approximately 63 seconds to become Ready, while the fifth required approximately 65 seconds.

The deployment returned to its minimum replica count approximately five minutes after the test ended.

The Chaos Mesh disruption occurred after the load test and is not included in the test performance results.

### Performance results

| Metric | Result |
|---|---:|
| Total HTTP requests | 10,519 |
| Failed HTTP requests | 0 |
| Median latency | 38.6 ms |
| p95 latency | 97.5 ms |
| Maximum latency | 4.25 s |
| Dropped iterations | 30 |
| Dropped iteration proportion | Approximately 0.3% |
| Maximum observed backend replicas | 5 |
| Error and latency thresholds | Passed |
| Dropped-iteration threshold | Failed |

The autoscaler successfully increased the backend replica count from two to five and subsequently returned it to two.

Although no executed HTTP requests failed, 30 scheduled iterations were not started. Therefore, the test did not satisfy all configured k6 thresholds.

### SLO impact

The observed HTTP request failure rate was 0%, and the p95 request latency of 97.5 ms remained substantially below the 500 ms latency objective.

The server error, failed request, slow request and p95 latency thresholds passed during the test.

However, the maximum observed request latency reached 4.25 seconds, demonstrating that individual requests experienced substantial delays despite the acceptable aggregate latency results.

The 30 dropped iterations indicate that some scheduled workload could not be generated on time. These iterations are not failed HTTP requests and are not directly included in the request-based availability SLI.

The exact seven-day availability and latency error budget consumption attributable to this test was not measured. The short-term k6 results do not independently establish compliance with the rolling seven-day SLOs.

### Scaling-related performance observations

Newly created backend pods reached approximately 83–95% of their configured CPU limits during the autoscaling test.

The distributed tracing investigation also identified a slow request immediately following a pod startup, with most of its latency outside the recorded SQL spans.

Together, these observations suggest that JVM warm-up and application startup overhead may contribute to temporary latency increases when new replicas begin receiving traffic.

The autoscaling documentation identifies cold replicas as a potential contributor to the dropped iterations. However, this explanation has not been conclusively established.

Potential improvements include:

- Warming up the application before marking new replicas as Ready.
- Reducing the scaling threshold to allow earlier replica creation.
- Investigating additional instrumentation for application processing outside the existing spans.

These improvements have not been tested.

### Autoscaling visibility

The production Grafana dashboard provides two visualisations for monitoring scaling behaviour:

- **Backend Scaling:** desired, current and ready backend replica counts.
- **Autoscaler input (KEDA):** observed backend request rate and the dynamic scaling threshold based on the number of ready replicas.

These panels allow scaling decisions, pod startup delays and subsequent recovery to be observed alongside application latency, HTTP errors and resource saturation.

![Autoscaler input during the production test](../performance/evidence/autoscaling-keda-input.jpg)

![Backend replica scaling during the production test](../performance/evidence/autoscaling-backend-scaling.jpg)

Detailed configuration, test observations and supporting evidence are available in [Automatic scaling](../cicd/autoscaling.md).

## Deployment under load

**Status: Tested – zero-failure objective not achieved**

The production deployment-under-load test was conducted on 14 December 2026 using k6 and a constant arrival-rate executor.

The test ran from 08:50:52 to 08:54:53 (UTC+2), with a target arrival rate of 10 RPS.

A production deployment involving actual pod replacement was triggered through GitLab CI/CD while the load test was running.

### Results

| Metric | Result |
|---|---:|
| Test duration | 4m 1.2s |
| Total HTTP requests | 2402 |
| Workload iterations | 2401 |
| Failed HTTP requests | 31 (1.29%) |
| Server errors | 31 (1.29%) |
| Average latency | 45.48 ms |
| p95 latency | 100.52 ms |
| p99 latency | 199.19 ms |
| Maximum latency | 1.4 s |
| Requests exceeding 500 ms | 7 (0.29%) |
| Dropped iterations | 0 |
| k6 exit code | 99 |
| Production deployment | Passed |

The latency thresholds passed, but the zero-failed-request objective was not achieved.

The production deployment eventually completed successfully. However, the full rollout extended beyond the four-minute test window, meaning that the test did not measure the entire deployment under continuous load.

### Failure analysis

During the rollout, one backend pod restarted four times and one Keycloak pod restarted twice.

Previous container logs confirmed refused connections to the PostgreSQL read-write service:

`cluster-postgresql-rw:5432`

The backend failed during Liquibase initialization, while Keycloak failed to establish a JDBC connection.

PostgreSQL connectivity failures are therefore a confirmed cause of application startup failures and a likely contributor to the observed HTTP errors.

The available evidence does not establish the individual cause of all 31 failed requests.

Kubernetes events also identified a temporary namespace memory quota restriction during the creation of an additional Keycloak replica.

At the time of the failed creation attempt, 7296 MiB of the 8192 MiB memory limit quota was allocated. The additional Keycloak pod required 1024 MiB, exceeding the remaining quota by 128 MiB.

This delayed replica creation until sufficient quota became available.

### SLO impact

The observed workload server error rate was approximately 1.29%, compared with the availability error allowance of 0.1%.

The test error rate was therefore approximately 12.9 times the allowed SLO error rate.

The proportion of slow workload requests was approximately 0.29%, below the latency error allowance of 5%.

These figures describe the short test window and do not represent the percentage of the seven-day error budget consumed. The production SLI also has a different measurement scope from the k6 workload.

### Recovery

The production deployment completed successfully, and all ten production pods were Running and Ready during the final validation.

Both PostgreSQL instances returned to a healthy state.

Chaos Mesh was active during the test, limiting the ability to isolate deployment-related effects from concurrent infrastructure disruptions.

Detailed results and supporting evidence are available in [Load testing](../performance/load-testing.md).

## Capacity estimate for twice the tested load

**Status: Predicted**

The highest tested fixed-replica workload was 50 RPS with two backend and two frontend replicas.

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

The production autoscaling test demonstrated that five backend replicas can be created successfully. However, this does not establish that the system can sustain a 100 RPS workload.

With the current autoscaling target of 10 backend RPS per replica, a hypothetical workload of 100 total RPS would generate approximately 90 backend RPS. The unconstrained scaling recommendation would therefore be nine replicas, but the configured maximum would restrict the deployment to five.

The current autoscaling threshold is intended to demonstrate scaling behaviour within the permitted test range rather than to represent the measured capacity of a replica.

### Updated production resource configuration

**Status: Verified configuration, predicted capacity**

Following the resource configuration changes deployed on 14 December 2026, each backend replica uses:

| Resource | Request | Limit |
|---|---:|---:|
| CPU | 50m | 350m |
| Memory | 448 MiB | 640 MiB |

Applying the same simplified CPU extrapolation to the updated CPU limit gives:

22.5 × (350 / 78.2) ≈ 101 backend RPS per replica.

This is an updated theoretical CPU saturation estimate based on measurements from the earlier staging configuration. It has not been validated through a new capacity test.

### Namespace resource quota

**Status: Verified quota usage and autoscaling behaviour, predicted additional scaling capacity**

The production namespace resource quota was inspected after the deployment and recovery and verified again on 17 December 2026.

| Resource | Current usage | Hard limit | Remaining quota |
|---|---:|---:|---:|
| CPU limits | 2500m | 4000m | 1500m |
| Memory limits | 5504 MiB | 8192 MiB | 2688 MiB |
| CPU requests | 390m | 4000m | 3610m |
| Memory requests | 2720 MiB | 8192 MiB | 5472 MiB |
| Storage requests | 4 GiB | 20 GiB | 16 GiB |

The current deployment contains two backend replicas.

Assuming that all other components retain their existing resource allocations, the following backend scaling configurations can be estimated:

| Backend replicas | Total namespace CPU limits | Total namespace memory limits | Within quota |
|---:|---:|---:|---|
| 2 | 2500m | 5504 MiB | Yes |
| 3 | 2850m | 6144 MiB | Yes |
| 4 | 3200m | 6784 MiB | Yes |
| 5 | 3550m | 7424 MiB | Yes |
| 6 | 3900m | 8064 MiB | Yes |
| 7 | 4250m | 8704 MiB | No |

The conservative estimate of four backend replicas for a hypothetical 100 RPS workload fits within the current namespace quota.

The production autoscaling test on 16 December demonstrated that the configured maximum of five backend replicas could be reached successfully.

With five backend replicas running, one additional backend surge replica could theoretically be created during a rolling update. However, this would leave only 100m of CPU limit quota and 128 MiB of memory limit quota available.

Simultaneous rolling updates of other components could therefore exceed the namespace quota.

The production deployment already demonstrated this type of temporary quota restriction when creating an additional Keycloak replica.

The quota calculation establishes resource allocation feasibility only. It does not guarantee sufficient physical node capacity, successful scheduling or application throughput.

Scaling to five replicas has been demonstrated, but the feasibility of an additional surge replica while running at maximum autoscaling capacity remains a theoretical estimate.

## Supporting evidence

- [Load testing methodology and results](../performance/load-testing.md)
- [Staging stepped load test output](../performance/evidence/staging-stepped-output.txt)
- [Staging CPU usage](../performance/evidence/staging-cpu.png)
- [Staging memory usage](../performance/evidence/staging-memory.png)
- [Staging CPU throttling](../performance/evidence/staging-throttling.png)
- [Production deployment-under-load output](../performance/evidence/production-steady-output.txt)
- [Production pod rollout observations](../performance/evidence/production-rollout-pods.txt)
- [Production validation and failure investigation](../performance/evidence/production-validation.txt)
- [Production Grafana dashboard 1](../performance/evidence/production-dashboard-1.png)
- [Production Grafana dashboard 2](../performance/evidence/production-dashboard-2.png)
- [Production Grafana dashboard 3](../performance/evidence/production-dashboard-3.png)
- [Pod spreading and disruption budgets](../cicd/disruption-budgets.md)
- [Automatic scaling configuration and results](../cicd/autoscaling.md)
- [Autoscaler input](../performance/evidence/autoscaling-keda-input.jpg)
- [Backend scaling](../performance/evidence/autoscaling-backend-scaling.jpg)
- [Distributed tracing](../architecture/tracing.md)
- [Staging feed request trace](../performance/evidence/tracing-staging-get-posts.png)
- [Staging image request trace](../performance/evidence/tracing-staging-image.png)
- [Staging vote request trace](../performance/evidence/tracing-staging-vote.png)
- [Production dashboard documentation](../monitoring/production-dashboard.md)
- [SLO analysis](phase4-slo.md)

## Limitations

- The staging dataset contained only one public post.
- The workload consisted of read-only, unauthenticated requests.
- Authenticated operations, write-heavy workloads and messaging were not tested.
- The stepped test used two backend replicas rather than an isolated single replica.
- Infrastructure metrics were sampled and may not capture short-lived resource spikes.
- No sustained saturation point was reached within the permitted load range.
- The breaking point and doubled-load capacity estimates depend on simplified scaling assumptions.
- The production deployment-under-load test did not cover the complete rollout and did not achieve the zero-failure objective.
- The updated backend resource configuration has not been validated through a new stepped capacity test.
- Namespace quota calculations do not establish actual node capacity or application throughput.
- Distributed tracing was unavailable during the original stepped load test, preventing retrospective confirmation of the original latency spike.
- Some backend processing remains uninstrumented, and Silo spans do not include the complete image transfer duration.
- The production autoscaling test did not meet the zero-dropped-iteration threshold.
- The precise cause of dropped iterations during autoscaling has not been established.
- The autoscaling test demonstrated short-term performance but did not quantify its exact impact on the rolling seven-day error budgets.