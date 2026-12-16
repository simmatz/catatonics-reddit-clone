# Load testing

This directory contains k6 scripts for testing application
performance and deployment reliability.

## Prerequisites

- k6 installed locally.
- Access to the Catatonics staging and production environments.
- Coordination with other team members to avoid concurrent tests.

On Windows, k6 can be installed using:

```powershell
winget install k6.k6
```

Verify the installation:

```powershell
k6 version
```

## Scripts

| File             | Purpose                                                        |
|------------------|----------------------------------------------------------------|
| `workload.js`    | Shared workload, environment validation and SLO thresholds     |
| `stepped.js`     | Stepped load test and smoke test in staging                    |
| `steady.js`      | Constant load during a production deployment                   |
| `autoscaling.js` | Two load steps in production that make KEDA scale `reddit-api` |

## Workload

The workload simulates public, read-only user actions:

| Action              | Probability |
|---------------------|------------:|
| Browse feed         |         40% |
| Open post           |         25% |
| View vote count     |         15% |
| Retrieve post image |         10% |
| Open frontend       |         10% |

Each iteration sends one HTTP request. Public post IDs are
discovered during setup.

The workload does not perform authentication, create posts,
submit votes or modify application data.

## Running the tests

Run the following commands from the repository root.

### Staging smoke test

```powershell
k6 run -e SMOKE=true loadtest/stepped.js
```

The smoke test runs for approximately 25 seconds with a
maximum target rate of 2 requests per second.

Use this test to verify connectivity and workload correctness
before running the full stepped test.

### Staging stepped load test

```powershell
k6 run loadtest/stepped.js
```

The test starts at 5 iterations per second and increases
the target rate through five stages:

| Stage |     Target rate | Duration |
|-------|----------------:|---------:|
| 1     | 10 iterations/s |      50s |
| 2     | 20 iterations/s |      50s |
| 3     | 30 iterations/s |      50s |
| 4     | 40 iterations/s |      50s |
| 5     | 50 iterations/s |      50s |

Each stage consists of a five-second ramp and a 45-second hold.

The planned load duration is 250 seconds. The executor uses
20 preallocated VUs and a maximum of 50 VUs.

### Saving test results

```powershell
$results = "$env:TEMP\catatonics-loadtest"
New-Item -ItemType Directory -Force $results

k6 run --out "json=$results\stepped-metrics.json" loadtest/stepped.js 2>&1 |
    Tee-Object -FilePath "$results\stepped-output.txt"

$LASTEXITCODE
```

The text output contains the aggregate test results.
The JSON output contains individual metric samples for
further analysis.

Raw metric files should be stored outside the repository.

### Production deployment under load

Coordinate the deployment with the team before starting.

```powershell
k6 run -e BASE_URL=https://catatonics-prod.kubernetes.devops.cs.ut.ee loadtest/steady.js
```

The test generates a constant arrival rate of 10 iterations
per second for four minutes, with a maximum of 50 VUs.

1. Verify that production is healthy.
2. Open the production Grafana dashboard.
3. Prepare a GitLab production deployment that will replace
   application pods.
4. Start the steady load test.
5. Trigger the production deployment immediately afterwards.
6. Monitor pod replacement, readiness, HTTP errors and latency.
7. Verify that the rollout completes during the test.
8. Save the test output and monitoring evidence.

A deployment that does not replace pods is not sufficient
to demonstrate deployment reliability under load.

The target is zero failed requests during the deployment.

## Thresholds

The tests use thresholds derived from the application SLOs.

| Metric                    | Threshold |
|---------------------------|-----------|
| Server error rate         | <= 0.1%   |
| Failed HTTP request rate  | <= 0.1%   |
| Requests exceeding 500 ms | <= 5%     |
| p95 request duration      | <= 500 ms |
| Dropped iterations        | 0         |

The production deployment test additionally requires:

- Zero failed HTTP requests.
- Zero server errors.
- All HTTP status checks to pass.

k6 returns a non-zero exit code if a configured threshold fails.

These short tests do not establish seven-day SLO compliance.

### Production autoscaling demonstration

Coordinate with the team before starting: only one load test at a time.

```powershell
k6 run -e BASE_URL=https://catatonics-prod.kubernetes.devops.cs.ut.ee loadtest/autoscaling.js
```

| Stage |     Target rate |        Duration | Expected `reddit-api` replicas |
|-------|----------------:|----------------:|-------------------------------:|
| 1     | 25 iterations/s | 20s ramp + 100s |                              3 |
| 2     | 50 iterations/s | 20s ramp + 140s |                              5 |

KEDA scales at 10 requests per second per replica, and about 90% of the workload goes to the API.
The replicas follow the load with a delay of about 1-2 minutes, and they go back to 2 about 5 minutes after the test.
Watch them during the test:

```bash
kubectl -n ns-catatonics-prod get hpa keda-hpa-reddit-api -w
```

## Safety restrictions

- Only test the Catatonics staging and production hostnames.
- Do not exceed 50 requests per second.
- Do not exceed 50 virtual users.
- Do not exceed five minutes per test run.
- Run only one load test at a time per team.
- Perform stress, breaking-point and general spike tests
  only in staging.
- Production load testing is restricted to coordinated
  autoscaling demonstrations and deployments under load.

The stepped script is restricted to staging, while the
steady deployment script and the autoscaling script are restricted to production.

## Results

Test results, resource measurements and Grafana evidence
are documented in:

[Load testing documentation](../docs/performance/load-testing.md)
