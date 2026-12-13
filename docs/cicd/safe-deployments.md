# Safe Deployments

## Environments and Deployment Process

The differences between staging and production and the process of promoting changes to production are described in [Deployment](deployment.md).

The CI/CD pipeline and manifest validation process are described in [Pipeline](pipeline.md).

## Implementation

Automatic rollback was enabled in [`scripts/deploy.sh`](https://gitlab.cs.ut.ee/devops/teams/catatonics/catdevops26-helm/-/blob/main/scripts/deploy.sh) in the Helm repository by adding the `--rollback-on-failure` flag to the Helm upgrade command.

The deployment uses the following options:

```bash
--wait --timeout 10m \
--rollback-on-failure \
```

If an upgrade fails, Helm restores the previous successful release and returns a non-zero exit code, causing the GitLab CI/CD job to fail.

Both staging and production use the same deployment script.

## Test 1 – Successful Deployment

- Environment: `ns-catatonics-staging`
- Pipeline: [#98578](https://gitlab.cs.ut.ee/devops/teams/catatonics/catdevops26-helm/-/pipelines/98578)
- Commit: `0063be9d`
- Result: Passed

Manifest validation and staging deployment completed successfully. Helm revision 21 was deployed, all 10 Pods were ready, and all Deployments had their expected number of ready replicas.

## Test 2 – Failed Deployment and Automatic Rollback

- Environment: `ns-catatonics-staging`
- Pipeline: [#98579](https://gitlab.cs.ut.ee/devops/teams/catatonics/catdevops26-helm/-/pipelines/98579)
- Deployment job: [#343692](https://gitlab.cs.ut.ee/devops/teams/catatonics/catdevops26-helm/-/jobs/343692)
- Helm version: v4.3.1
- Result: Failed, as expected

A pipeline was manually triggered with the variable `API_TAG=rollback-test-nonexistent`. No invalid configuration was committed to the repository.

Manifest validation passed, but the new API Pod entered `ErrImagePull` and `ImagePullBackOff` states. After the 10-minute timeout, Helm automatically rolled back the release.

The deployment job failed with exit code 1 after 10 minutes and 19 seconds. The production deployment was skipped.

The job log confirmed the rollback:

```text
Error: UPGRADE FAILED: release reddit failed, and has been rolled back due to rollback-on-failure being set
```

```text
ERROR: Job failed: command terminated with exit code 1
```

## Verification

Helm release history confirmed the following revisions:

| Revision | Status | Description |
|---|---|---|
| 21 | Superseded | Upgrade complete |
| 22 | Failed | API Deployment not ready |
| 23 | Deployed | Rollback to 21 |

The Kubernetes state before the failed deployment and after the automatic rollback was compared:

| Metric | Before | After |
|---|---|---|
| API image tag | `44dcf466` | `44dcf466` |
| Frontend image tag | `35a3ba24` | `35a3ba24` |
| Ready Pods | 10/10 | 10/10 |
| API ready replicas | 2/2 | 2/2 |
| Frontend ready replicas | 2/2 | 2/2 |
| Keycloak ready replicas | 2/2 | 2/2 |
| RabbitMQ ready replicas | 1/1 | 1/1 |
| Pod restarts | 0 | 0 |

The original working Pods remained in place, and the failed Pod was removed automatically.

Production was not affected by the test. Continuous HTTP availability was not measured during the rollback test. Helm rollback restores chart-managed resources but does not reverse database migrations or changes to externally managed Secrets.

## Graceful Shutdown Implementation

Both the backend and frontend use a Kubernetes RollingUpdate strategy with `maxSurge: 1` and `maxUnavailable: 0`. New Pods must become ready before existing Pods are terminated.

The graceful shutdown configuration is as follows:

| Configuration | Backend | Frontend |
|---|---|---|
| Replicas | 2 | 2 |
| maxSurge | 1 | 1 |
| maxUnavailable | 0 | 0 |
| minReadySeconds | 10 seconds | 10 seconds |
| preStop delay | 10 seconds | 5 seconds |
| Termination grace period | 45 seconds | 30 seconds |
| Shutdown mechanism | Spring Boot graceful shutdown | `nginx -s quit` |
| Readiness probe endpoint | `/readyz` | `/` |
| Readiness probe period | 10 seconds | 10 seconds |

The backend uses `server.shutdown: graceful` with a shutdown phase timeout of 20 seconds. Scheduled tasks are also configured to await termination for up to 10 seconds.

The preStop delays allow time for traffic to be redirected away from terminating Pods. Spring Boot then allows active HTTP requests to complete, while Nginx uses its graceful quit command.

Both Deployments use `minReadySeconds: 10`, requiring new Pods to remain ready for at least 10 consecutive seconds before they are considered available. This reduces the risk of terminating existing Pods before their replacements are stable. Previously, the default value of 0 seconds was used.

## Controlled Rolling Updates

An optional `ROLLOUT_TOKEN` CI/CD variable was introduced in the Helm repository to enable controlled rolling updates in staging without changing application image versions.

The token is added as an annotation to the backend and frontend Pod templates. Changing its value triggers a rolling update of both Deployments.

The deployment script preserves the existing token during subsequent staging deployments unless a new value is provided. This prevents unnecessary Pod replacements.

The variable is only processed for staging deployments.

## Test 3 – Rolling Update Under Continuous Traffic

- Date: 11 December 2026
- Environment: `ns-catatonics-staging`
- Pipeline: [#98588](https://gitlab.cs.ut.ee/devops/teams/catatonics/catdevops26-helm/-/pipelines/98588)
- Commit: `369c814f`
- Pipeline duration: 1 minute and 55 seconds
- Result: Passed

At the time of this test, both Deployments used the default minReadySeconds value of 0. The value was subsequently increased to 10 seconds and verified in Test 4.

The pipeline was manually triggered with the following variable:

`ROLLOUT_TOKEN=graceful-shutdown-test-1`

A PowerShell script continuously sent HTTP GET requests to the following staging endpoints before, during and after the deployment:

- Backend: `/api/v1/posts`
- Frontend: `/`

HTTP status codes, timestamps and response times were recorded in a CSV file. Kubernetes Pod states and backend application logs were monitored throughout the deployment.

### HTTP Test Results

The test ran from 03:24:22 to 03:31:52 (UTC+2), covering approximately 7 minutes and 30 seconds.

| Metric | Backend | Frontend |
|---|---:|---:|
| Total requests | 367 | 366 |
| Successful requests | 367 | 366 |
| Failed requests | 0 | 0 |
| Success rate | 100% | 100% |
| Average response time | 106.06 ms | 92.32 ms |
| Minimum response time | 82.10 ms | 67.60 ms |
| Maximum response time | 901.92 ms | 204.11 ms |

All 733 recorded HTTP requests returned status code 200. No failed requests were observed during the test.

### Graceful Shutdown Verification

Both original backend Pods produced the following log messages during termination:

```
Commencing graceful shutdown. Waiting for active requests to complete
Graceful shutdown complete
```

The logs also confirmed that database connection pools were closed:

```
HikariPool-1 - Shutdown initiated...
HikariPool-1 - Shutdown completed.
```

Both original frontend Pods reached the Completed state during termination.

The original backend Pods briefly displayed the Error state during termination. However, application logs confirmed successful graceful shutdown and database connection pool closure for both Pods. Their exact container exit codes were not captured.

### Deployment Verification

Helm revision 26 was successfully deployed. Both backend Pods and both frontend Pods were replaced during the rolling update.

| Metric | Before | After |
|---|---:|---:|
| Ready Pods | 10/10 | 10/10 |
| Backend ready replicas | 2/2 | 2/2 |
| Frontend ready replicas | 2/2 | 2/2 |
| Keycloak ready replicas | 2/2 | 2/2 |
| RabbitMQ ready replicas | 1/1 | 1/1 |
| Pod restarts | 0 | 0 |

Manifest validation and staging deployment completed successfully. Production was not deployed as part of this test.

The test demonstrated a successful rolling update without observed HTTP request failures and confirmed graceful shutdown of both backend instances.

This was a continuous-traffic availability test rather than a high-load stress test. It does not guarantee uninterrupted availability under all workloads. Individual in-flight requests and Nginx shutdown logs were not separately verified.

## Test 4 – Controlled Rolling Restart

- Date: 11 December 2026
- Environment: `ns-catatonics-staging`
- Test duration: approximately 6 minutes and 13 seconds
- Result: Passed

After configuring `minReadySeconds: 10` for both application Deployments, a controlled rolling restart was performed using:

```bash
kubectl rollout restart deployment/reddit-api deployment/reddit-app -n ns-catatonics-staging

kubectl rollout status deployment/reddit-api -n ns-catatonics-staging --timeout=10m

kubectl rollout status deployment/reddit-app -n ns-catatonics-staging --timeout=10m
```

Continuous HTTP requests were sent to the backend (`/api/v1/posts`) and frontend (`/`) before, during and after Pod replacement.

The test ran from 03:44:00 to 03:50:13 (UTC+2).

### HTTP Test Results

| Metric | Backend | Frontend | Total |
|---|---:|---:|---:|
| Total requests | 302 | 302 | 604 |
| Successful requests | 302 | 302 | 604 |
| Failed requests | 0 | 0 | 0 |
| Success rate | 100% | 100% | 100% |

All recorded requests returned HTTP status code 200.

### Deployment Verification

Both Deployments reported `successfully rolled out`. All four application Pods were replaced.

| Metric | Before | After |
|---|---|---|
| Ready Pods | 10/10 | 10/10 |
| Backend ready replicas | 2/2 | 2/2 |
| Frontend ready replicas | 2/2 | 2/2 |
| Keycloak ready replicas | 2/2 | 2/2 |
| RabbitMQ ready replicas | 1/1 | 1/1 |
| Pod restarts | 0 | 0 |

The test achieved the goal of zero failed requests during application Pod replacement. No new application version was deployed, and production was not affected.

The test used continuous low-rate HTTP traffic rather than a high-load workload. A more realistic load test will follow in Week 14.