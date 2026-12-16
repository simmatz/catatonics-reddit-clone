# Automatic scaling

In production `reddit-api` scales automatically between **2 and 5 replicas** with **KEDA**, on the rate of requests that Traefik sends to it.
Staging keeps a fixed number of 2 replicas. Times below are local time (Europe/Tallinn).

## HPA or KEDA

We use KEDA. It creates and drives a normal HorizontalPodAutoscaler (`keda-hpa-reddit-api`), but feeds it a metric from our own
VictoriaMetrics tenant instead of the CPU usage from the Kubernetes metrics API:

- **The request rate is what the load is.** A k6 test or real users set it directly, so the replica count follows the load in a predictable way:
  25 iterations/s gave 3 replicas, 50 iterations/s gave 5.
- **CPU would be a poor signal for `reddit-api`.** A CPU-based HPA targets a percentage of the CPU request, and the request is only 50m:
  the mean of the staging load test window (about 17m) is 34 %, its peak (about 78m) 156 %. A starting JVM also uses a lot of CPU, so every new replica would push
  the average up and could trigger the next one.
- KEDA reads the tenant through its Prometheus API without credentials (`TriggerAuthentication` is not needed).

## Which deployments, and why

| Deployment                 | Scaled | Why                                                                                                                         |
|----------------------------|--------|-----------------------------------------------------------------------------------------------------------------------------|
| `reddit-api`               | yes    | All work of a request happens here: token check, SQL, Silo calls. It is the only component whose CPU rose in the load tests |
| `reddit-app` (nginx)       | no     | Serves static files, about 0.5m CPU at 50 iterations/s. A third replica would add nothing                                   |
| `reddit-keycloak`          | no     | Needed only for logins and token refreshes, which are rare; every replica costs 1Gi of memory limit                         |
| PostgreSQL, Silo, RabbitMQ | no     | Stateful or single by design, see [high-availability.md](../architecture/high-availability.md)                              |

Only production scales. In staging the stepped load tests look for the capacity of a fixed number of replicas (Analysis B),
and replicas that change during the test would hide it.

## How it works

```text
Traefik counts the requests to reddit-api (traefik_service_requests_total)
  -> course vmagent writes them into our VictoriaMetrics tenant
  -> KEDA runs the query every 30 s
  -> HPA keda-hpa-reddit-api: replicas = ceil(requests per second / 10), between 2 and 5
  -> Deployment reddit-api
```

The ScaledObject is the template `reddit/templates/reddit-api-scaledobject.yaml` of [catdevops26-helm](https://gitlab.cs.ut.ee/devops/teams/catatonics/catdevops26-helm),
with the values `api.autoscaling` in `values.yaml`. It is rendered only when `api.autoscaling.enabled` is true, which `values-prod.yaml` sets.

| Setting         | Value                                                                                                                   |
|-----------------|-------------------------------------------------------------------------------------------------------------------------|
| Replicas        | `minReplicaCount: 2`, `maxReplicaCount: 5`                                                                              |
| Query           | `sum(rate(traefik_service_requests_total{service=~"ns-catatonics-prod-reddit-api-.*"}[1m])) or vector(0)`               |
| Threshold       | `10`: target requests per second per replica                                                                            |
| `serverAddress` | `http://vm-vmselect.victoria-metrics.svc:8481/select/201744360/prometheus`, from the Grafana dashboard "Team endpoints" |

- Traefik names the service `ns-catatonics-prod-reddit-api-8081@kubernetes`. Without traffic the series does not exist at all,
  so `or vector(0)` makes the query return 0 instead of nothing.
- **The threshold is low on purpose.** Two replicas handle the 50 requests per second that the course allows for load tests
  (staging stepped test: p95 89 ms, no errors, see [load-testing.md](../performance/load-testing.md)). A threshold near the real capacity would
  never scale within these limits. About 90 % of the k6 workload goes to the API, so 50 iterations/s are about 45 req/s and 5 replicas.
- **The Deployment has no `replicas` field while autoscaling is on.** The HPA sets the replica count; if the chart set it too, every deploy
  would reset it to 2.
- **One-time handover when autoscaling was switched on.** Helm applies with server-side apply and was the only owner of `replicas`.
  When the chart stops setting a field that only Helm owns, the API server removes it and the Deployment falls back to 1 replica
  (checked with a server dry-run). Before the first deploy with autoscaling, a second field manager took over the field, so it stayed at 2:

  ```bash
  printf 'apiVersion: apps/v1\nkind: Deployment\nmetadata:\n  name: reddit-api\nspec:\n  replicas: 2\n' | kubectl -n ns-catatonics-prod apply --server-side --field-manager=handover-to-hpa --validate=false -f -
  ```

- **Scaling down** waits for the default stabilization window of the HPA, 5 minutes after the last higher recommendation.
- The CI ServiceAccount of production may manage `scaledobjects.keda.sh` (`infra/k8s-bootstrap/cicd-rbac-prod.yaml`).
  If KEDA cannot read the metric, the ScaledObject does not become ready, the deploy times out and is rolled back (predicted).

## Dashboard

Dashboard **Catatonics - Production Monitoring** in Grafana:

- **Backend Scaling**: desired, current and ready replicas of `reddit-api` (kube-state-metrics).
- **Autoscaler input (KEDA)**: the query of the ScaledObject and, dashed, the scale-up threshold `10 x ready replicas`.
  While the request rate is above the dashed line, KEDA adds replicas.

The graphs are about 1 minute behind the Kubernetes events: kube-state-metrics and Traefik are scraped at intervals.

![Autoscaler input during the test](../performance/evidence/autoscaling-keda-input.jpg)

![Backend Scaling during the test](../performance/evidence/autoscaling-backend-scaling.jpg)

## Test: 2026-12-16 in production

`loadtest/autoscaling.js` (see [loadtest/README.md](../../loadtest/README.md)): the shared read-only workload, 25 iterations/s for 2 minutes,
then 50 iterations/s for 2 minutes 40 seconds; 4 minutes 40 seconds in total, at most 50 VUs. Replicas recorded every 10 seconds with
`kubectl get hpa`, times from the Kubernetes events.

| Time     | What happened                                                                             |
|----------|-------------------------------------------------------------------------------------------|
| 15:08:05 | Test started, 25 iterations/s                                                             |
| 15:09:12 | Request rate above 10 per replica, HPA: **3** replicas. New Pod ready at 15:10:07         |
| 15:10:10 | 50 iterations/s, HPA: **4**. Ready at 15:11:13                                            |
| 15:11:25 | HPA: **5**. Ready at about 15:12:30                                                       |
| 15:12:46 | Test ended                                                                                |
| 15:15:11 | Chaos Mesh killed one of the five Pods, the ReplicaSet replaced it (not part of the test) |
| 15:16:56 | HPA: **4**, then **3** at 15:17:11 and **2** at 15:17:41                                  |

Results (tested):

- Scaling 2 -> 3 -> 4 -> 5 -> 2. The HPA decided about 1 minute after the load rose, and a new Pod was ready about 55 seconds later.
  Back at 2 replicas about 5 minutes after the test.
- k6: 10,519 requests, **0 failed**, p95 97.5 ms, median 38.6 ms. The SLO thresholds for errors, server errors, slow requests and p95 passed.
- The threshold `dropped_iterations: count==0` **failed: 30 of about 10,550 iterations (0.3 %) were not started**, because all VUs were busy
  for a moment (up to 43 VUs, slowest response 4.25 s).

Why iterations were dropped (predicted, not proven): a new replica gets its share of the traffic as soon as it is ready, while its JVM is
still cold. The first requests to a new Pod are slow: in the tracing tests, the first `GET /api/v1/posts` after a start took 1.3 s
(see [tracing.md](../architecture/tracing.md)), and in this test the CPU of the new Pods reached 83-95 % of their 350m limit
(dashboard panel "CPU Saturation"). New Pods appeared three times during the test. Ways to reduce it, not tried: warm the application up
before the readiness probe passes, or a lower threshold so that replicas start before the load reaches them.

## Limits

- **A monitoring outage looks like zero traffic.** KEDA reads the same VictoriaMetrics as the dashboard. When the course monitoring stopped
  receiving data on 2026-12-16 at 21:01 ([incident 8](../analysis/phase-4-incidents.md)), the query returned 0 and the HPA kept
  2 replicas. With our traffic this is safe, but under real peak load the autoscaler would not add replicas while the metrics are missing.
- **About 2 minutes until a new replica serves**: about 1 minute until the rate is visible and decided on, about 1 minute for the JVM to start.
  A faster spike is handled by the replicas that already run.
- **Quota.** 5 replicas and one extra Pod of a rolling update fit into the quota, see [kubernetes.md](kubernetes.md#resources-and-quota).

## Checking

```bash
kubectl -n ns-catatonics-prod get scaledobject,hpa
```

`READY` of the ScaledObject must be `True`. The HPA shows the metric per replica, for example `0/10 (avg)` without load.
If `READY` is `False`, `kubectl -n ns-catatonics-prod describe scaledobject reddit-api` shows the error of the query.
