# Load testing

## Test environment

The staging load tests were executed locally using k6 v2.4.0 against `https://catatonics.kubernetes.devops.cs.ut.ee` on 12 December 2026.

The namespace was `ns-catatonics-staging`. Two backend replicas, two frontend replicas, two PostgreSQL instances, two Keycloak replicas, one RabbitMQ pod and one Silo pod were running. No HPA was configured in staging at the time of the test.

The production deployment-under-load test was executed on 14 December 2026 against `https://catatonics-prod.kubernetes.devops.cs.ut.ee` in the `ns-catatonics-prod` namespace.

Production initially had the same replica counts as staging. No HPA was configured at the time of the test. The deployment included updated resource settings and the Keycloak topology spread configuration.

Chaos Mesh was active in production during the test.

## Workload

The scripts are located in [`loadtest/`](../../loadtest/). The workload uses read-only HTTP requests, with one request per iteration and redirects disabled. Public post IDs are discovered in setup using one additional feed request.

| User action | Endpoint | Configured share |
|---|---|---:|
| Browse feed | `/api/v1/posts?limit=20` | 40% |
| Open post | `/api/v1/posts/{id}` | 25% |
| View vote count | `/api/v1/posts/{id}/votes/count` | 15% |
| Retrieve image | `/api/v1/posts/{id}/image` | 10% |
| Open frontend | `/` | 10% |

The shares are probabilities, not measured request counts. If no public post has an image, image requests fall back to feed requests.

## SLOs and thresholds

The availability SLO is 99.9% non-5xx responses and the latency SLO is 95% of requests completed within 500 ms over seven days.

The staging load tests apply corresponding thresholds to the short test runs, with additional checks for unexpected HTTP responses and dropped iterations. The production deployment-under-load test uses stricter availability thresholds, as described below.

| k6 metric | Threshold |
|---|---|
| `server_errors` | `rate<=0.001` |
| `http_req_failed` | `rate<=0.001` |
| `slow_requests` | `rate<=0.05` |
| `http_req_duration` | `p(95)<=500` |
| `dropped_iterations` | `count==0` |

The k6 latency measurements include network effects and are not identical to the server-side latency SLI. The workload also includes frontend requests, while the production SLI is backend-specific.

## Staging smoke test

A smoke test was executed using the `ramping-arrival-rate` executor, with a maximum of 2 iterations/s, five VUs and a planned duration of 25 seconds.

| Metric | Result |
|---|---:|
| HTTP requests | 48 |
| Completed iterations | 47 |
| Failed requests | 0 |
| Average latency | 57.22 ms |
| p95 latency | 120.01 ms |
| Slow requests | 0 |
| Dropped iterations | 0 |

All thresholds passed.

## Staging stepped load test

**Test period:** 2026-12-12 16:09:18–16:13:29 (UTC+2).

The `ramping-arrival-rate` executor started at 5 iterations/s and increased the target to 10, 20, 30, 40 and 50 iterations/s.

Each stage consisted of a five-second ramp and a 45-second hold. The test used 20 preallocated VUs, a maximum of 50 VUs and a ten-second graceful stop. The planned load duration was 250 seconds.

| Metric | Result |
|---|---:|
| Actual execution duration | 4m 10.1s |
| HTTP requests | 7,388 |
| Completed iterations | 7,387 |
| Successful status checks | 7,387 / 7,387 |
| Average HTTP request rate | 29.54 req/s |
| Highest configured arrival rate | 50 iterations/s |
| Failed HTTP requests | 0 |
| Server errors | 0 |
| Average latency | 40.05 ms |
| Median latency | 32.38 ms |
| p95 latency | 89.07 ms |
| p99 latency | 135.86 ms |
| Maximum latency | 1.35 s |
| Slow requests (>500 ms) | 6 / 7,387 (0.08%) |
| Dropped iterations | 0 |
| Interrupted iterations | 0 |
| Peak observed active VUs | 8 |
| Exit code | 0 |

All five thresholds passed. The test completed the configured load profile without dropped iterations or HTTP failures. No pod restarts or changes in ready replica counts were visible in the monitoring graphs.

The aggregate results do not establish the maximum capacity or the breaking point of the application.

Full output: [staging-stepped-output.txt](evidence/staging-stepped-output.txt).

## Resource measurements

The following values were recorded from the staging Grafana dashboard using:

- `container_cpu_usage_seconds_total` (one-minute rate, converted to millicores).
- `container_memory_working_set_bytes` (displayed in MiB).

Each listed pod had one application container in the observed resource configuration.

The CPU panel covers approximately 16:03–16:17 and the memory panel 16:04–16:18 (UTC+2). These windows include the test and surrounding baseline/recovery periods.

Means therefore represent the displayed windows, not just the load period. Peaks are maxima of the displayed samples, not instantaneous maxima.

| Pod | Mean CPU (mCPU) | Peak CPU (mCPU) | Mean memory (MiB) | Peak memory (MiB) |
|---|---:|---:|---:|---:|
| reddit-api-5475c797f8-2s2mt | 16.7 | 68.8 | 409 | 420 |
| reddit-api-5475c797f8-mrpnx | 18.2 | 78.2 | 404 | 420 |
| reddit-app-67ffc6f4f-5qw4h | 0.150 | 0.559 | 13.8 | 13.8 |
| reddit-app-67ffc6f4f-6jk25 | 0.158 | 0.530 | 13.8 | 13.8 |
| cluster-postgresql-1 | 4.28 | 5.46 | 67.5 | 67.6 |
| cluster-postgresql-2 | 8.07 | 23.3 | 182 | 184 |
| reddit-keycloak-79d47c56b4-jz7x9 | 1.11 | 1.55 | 549 | 549 |
| reddit-keycloak-79d47c56b4-wr4hq | 1.37 | 2.18 | 514 | 515 |
| rabbitmq-75d6455697-r2hdl | 4.85 | 6.07 | 126 | 130 |
| silo-0 | 1.36 | 4.60 | 99.0 | 124 |

### Resource configuration at test time

| Component | CPU request | CPU limit | Memory request | Memory limit |
|---|---:|---:|---:|---:|
| Backend | 100m | 400m | 512Mi | 768Mi |
| Frontend | 50m | 100m | 64Mi | 256Mi |
| PostgreSQL | 100m | 200m | 256Mi | 512Mi |
| Keycloak | 100m | 400m | 512Mi | 1Gi |
| RabbitMQ | 100m | 300m | 256Mi | 512Mi |
| Silo | 100m | 200m | 256Mi | 512Mi |

### Backend CPU throttling

Throttling was measured as the percentage of CFS scheduling periods in which CPU throttling occurred, using one-minute rates of `container_cpu_cfs_throttled_periods_total` and `container_cpu_cfs_periods_total`.

This is not the percentage of CPU time lost.

| Pod | Mean throttling | Peak throttling |
|---|---:|---:|
| reddit-api-5475c797f8-2s2mt | 1.36% | 5.92% |
| reddit-api-5475c797f8-mrpnx | 1.42% | 6.96% |

These values are from the approximately 16:04–16:18 monitoring window. An earlier overlapping dashboard view showed a higher peak of 8.33% for the second backend pod. The different sampling windows mean the displayed maxima should not be treated as exact absolute peaks.

### Observations for resource sizing

- The highest displayed backend CPU usage was 78.2m, approximately 19.6% of the configured 400m CPU limit. Measurable CPU throttling nevertheless occurred.
- Both backend pods reached 420 MiB of working-set memory, below their 512 MiB request and 768 MiB limit.
- Both Keycloak pods exceeded their 512 MiB memory request, reaching 549 and 515 MiB respectively.
- PostgreSQL and Silo showed increased resource usage around the load period.
- The read-only workload does not sufficiently exercise authentication, message processing or write-heavy database operations to justify aggressive resource reductions for those components.

These observations are inputs to resource sizing, not final production resource recommendations.

## Grafana evidence

### Container CPU usage

![Container CPU usage](evidence/staging-cpu.png)

Additional screenshot showing the Silo pod in the legend:

![Container CPU usage - Silo](evidence/staging-cpu-silo.png)

### Container memory usage

![Container memory usage](evidence/staging-memory.png)

Additional screenshot showing the Silo pod in the legend:

![Container memory usage - Silo](evidence/stagig-memory-silo.png)

### Backend CPU throttling

![Backend CPU throttling](evidence/staging-throttling.png)

## Limitations

The staging dataset contained only one public post with an image. The test does not represent a large dataset, authenticated sessions, write operations or a single-replica deployment.

The aggregate k6 summary does not establish per-stage latency or a capacity knee; those require analysis of the saved raw metrics.

Grafana request-rate and latency metrics have different scope and aggregation windows from k6, so their values should not be compared directly.

The short test does not demonstrate seven-day SLO compliance.

## Production deployment under load

**Test period:** 2026-12-14 08:50:52–08:54:53 (UTC+2).

### Test configuration

The `steady.js` script uses the `constant-arrival-rate` executor with a target of 10 iterations/s over four minutes, 20 preallocated VUs and a maximum of 50 VUs.

The test was started before triggering the manual production deployment job in GitLab CI/CD. Kubernetes pod transitions were monitored throughout the rollout.

The production test uses stricter availability thresholds than the staging test, requiring zero failed HTTP requests, zero server errors and successful status checks for every workload iteration.

### Test results

| Metric | Result |
|---|---:|
| Actual execution duration | 4m 1.2s |
| Target arrival rate | 10 iterations/s |
| HTTP requests | 2,402 |
| Completed iterations | 2,401 |
| Failed HTTP requests | 31 / 2,402 (1.29%) |
| Server errors | 31 / 2,401 (1.29%) |
| Successful status checks | 2,370 / 2,401 (98.70%) |
| Average latency | 45.48 ms |
| Median latency | 31.85 ms |
| p95 latency | 100.52 ms |
| p99 latency | 199.19 ms |
| Maximum latency | 1.4 s |
| Slow requests (>500 ms) | 7 / 2,401 (0.29%) |
| Dropped iterations | 0 |
| Interrupted iterations | 0 |
| Peak observed active VUs | 4 |
| Exit code | 99 |
| Production deployment | Passed |

### Threshold evaluation

| Metric | Threshold | Result | Status |
|---|---|---:|---|
| http_req_failed | rate == 0 | 1.29% | Failed |
| server_errors | rate == 0 | 1.29% | Failed |
| checks | rate == 1 | 98.70% | Failed |
| http_req_duration | p95 <= 500 ms | 100.52 ms | Passed |
| slow_requests | rate <= 0.05 | 0.29% | Passed |
| dropped_iterations | count == 0 | 0 | Passed |

The latency thresholds passed, but the zero-failure deployment objective was not achieved. The test recorded 31 failed HTTP requests while the production rollout was in progress.

The deployment itself completed successfully, although the full rollout extended beyond the original four-minute load test.

### Deployment observations

The production deployment replaced the application pods and updated the backend resource configuration.

The following behaviour was observed:

- One new backend pod restarted four times before becoming Ready.
- One new Keycloak pod restarted twice before becoming Ready.
- PostgreSQL temporarily entered a degraded state.
- HTTP errors increased during the deployment.
- The production deployment eventually completed successfully.
- All ten production pods were Running and Ready during the final validation.
- Both PostgreSQL instances returned to a healthy state.

### Failure investigation

The previous container logs of the affected backend and Keycloak pods were inspected.

Both components reported the following database connection error:

> Connection to cluster-postgresql-rw:5432 refused.

The backend failed during Liquibase initialization, while Keycloak failed to establish a JDBC connection.

These logs confirm that temporary PostgreSQL connectivity failures caused application startup failures during the rollout.

Database unavailability is a likely contributor to the failed HTTP requests observed by k6. However, the available evidence does not establish the individual cause of every failed request.

### Resource quota restriction

Kubernetes events also showed repeated failures to create an additional Keycloak pod because the namespace memory limit quota would have been exceeded.

| Resource | Value |
|---|---:|
| Namespace memory limit quota | 8192 MiB |
| Allocated memory limits at failure | 7296 MiB |
| Remaining quota | 896 MiB |
| Additional Keycloak pod memory limit | 1024 MiB |
| Quota shortfall | 128 MiB |

The rollout continued once sufficient quota became available.

This demonstrates that rolling updates can temporarily encounter namespace resource quota restrictions even when the steady-state deployment fits within the available quota.

The quota measures configured container resource limits rather than actual memory consumption.

### Resource configuration after deployment

The updated backend resource configuration was verified in production:

| Resource | Request | Limit |
|---|---:|---:|
| CPU | 50m | 350m |
| Memory | 448Mi | 640Mi |

The production namespace reported the following resource quota usage after recovery:

| Resource | Used | Hard limit |
|---|---:|---:|
| CPU limits | 2500m | 4000m |
| Memory limits | 5504Mi | 8192Mi |
| CPU requests | 390m | 4000m |
| Memory requests | 2720Mi | 8192Mi |
| Storage requests | 4Gi | 20Gi |

### Chaos Mesh activity

Chaos Mesh remained active during the production deployment.

Kubernetes events confirmed that a frontend pod was terminated by Chaos Mesh after the rollout. A replacement pod was created and became Ready.

The effects of the deployment and concurrent chaos activity cannot be completely separated using the available monitoring evidence.

### Conclusion

The production deployment completed successfully and all components recovered. However, the zero-failed-request objective was not achieved.

Temporary database connectivity failures and namespace resource quota restrictions were identified during the rollout.

Future improvements should focus on database availability during deployments, application startup resilience and sufficient resource quota headroom for rolling updates and autoscaling.

The test does not demonstrate a fully uninterrupted deployment or seven-day SLO compliance.

### Test limitations

- The full production rollout did not finish within the original four-minute load test.
- A second load test was accidentally initiated after the original run.
- The original aggregate k6 summary was preserved, but detailed raw metrics may have been overwritten by the second invocation.
- Grafana observations may include traffic from the second invocation.
- The cause of each individual failed HTTP request could not be established.
- The workload does not exercise authenticated sessions or write operations.

### Production Grafana evidence

The following screenshots show production monitoring during and around the deployment-under-load test.

The monitoring window covers approximately 08:43–08:57 (UTC+2), including the baseline, deployment and recovery periods.

The dashboard shows increased HTTP errors, temporary reductions in PostgreSQL readiness and increased backend and Keycloak restart counts. The monitored components subsequently recovered.

Grafana metrics use different aggregation windows and measurement scopes from k6. The screenshots may also include traffic from the second test invocation.

![Production application status and HTTP metrics](evidence/production-dashboard-1.png)

![Production replica readiness and pod restarts](evidence/production-dashboard-2.png)

![Production resource saturation](evidence/production-dashboard-3.png)

### Additional production evidence

- [Original k6 test output](evidence/production-steady-output.txt)
- [Pod rollout observations](evidence/production-rollout-pods.txt)
- [Post-deployment validation and failure investigation](evidence/production-validation.txt)
