# Health checks and probes

Kubernetes asks every workload whether it is alive and whether it can take traffic. The answers decide when a container is restarted
and which Pods receive requests. This page describes the endpoints of `reddit-api`, the probes of all workloads and how to test them.

## Probe types

| Probe     | Question                      | If it fails                                                                                      |
|-----------|-------------------------------|--------------------------------------------------------------------------------------------------|
| Startup   | Has the application started?  | Container is restarted after the threshold. Liveness and readiness are paused until it succeeds. |
| Liveness  | Is the process still working? | Container is **restarted**.                                                                      |
| Readiness | Can it accept traffic now?    | Pod is removed from the Service, **not restarted**. Rollouts wait for it.                        |

## Endpoints of `reddit-api`

Implemented in `HealthController`, both are public in `SecurityConfig` (no JWT needed).

| Endpoint   | Checks                                         | Success    | Failure                       | Used by                    |
|------------|------------------------------------------------|------------|-------------------------------|----------------------------|
| `/healthz` | Nothing, only that the application answers     | `200` `ok` | none, the Pod does not answer | startup and liveness probe |
| `/readyz`  | Only that the application is not shutting down | `200` `ok` | `503` `shutting down`         | readiness probe            |

Design decisions:

- **`/healthz` has no dependencies.** If it checked the database, a short database outage would fail the liveness probe of every API Pod
  and all of them would be restarted at once, which cannot fix the database.
- **`/readyz` checks no dependency, also not the database.** It answers `503` only after the shutdown has started, so a Pod that stops
  gets no new requests. Until week 13 it also checked the database. With two replicas that share one database, a database outage made
  every Pod not ready at once: the Service had no endpoint (`503` from Traefik instead of an error from the API) and the API came back
  only with the next readiness probe, up to 10 s after the database (measured in the failover test of week 13: 9 s).
  Without the check, requests that need the database fail while it is down and work again as soon as it is back.
- **Requests do not wait long for the database.** `spring.datasource.hikari.connection-timeout` is 5 s (default 30 s), so during a
  failover a request fails after at most 5 s instead of hanging.
- **The endpoints are not reachable from the internet.** The Ingress forwards only `/api/v1` to the API. The probes talk to the Pod directly.
- The Actuator endpoints (`/actuator/health/*`) still exist, but no probe uses them.

## Probes of the workloads

| Workload             | Startup                      | Readiness                              | Liveness                              |
|----------------------|------------------------------|----------------------------------------|---------------------------------------|
| `reddit-api`         | `GET /healthz` (up to 300 s) | `GET /readyz`, timeout 3 s             | `GET /healthz`                        |
| `reddit-app` (nginx) | none                         | `GET /`                                | `GET /`                               |
| `reddit-keycloak`    | `GET /auth/health/started`   | `GET /auth/health/ready`               | `GET /auth/health/live`               |
| `cluster-postgresql` | `GET /healthz` on port 8000  | `GET /readyz` on port 8000             | `GET /healthz` on port 8000           |
| `silo`               | none                         | `GET /minio/health/ready`, timeout 3 s | `GET /minio/health/live`, timeout 3 s |

Notes:

- The startup probe of `reddit-api` and `reddit-keycloak` allows 30 failures with a period of 10 s. This covers the slow start
  (Liquibase migrations, Keycloak initialisation), and liveness cannot kill the application during that time.
- The probes of the PostgreSQL Pods are set by the CloudNativePG operator and answered by its instance manager in the Pod.
- Silo is checked over HTTP. The earlier `silo healthcheck` commands started a new process for every check and sometimes needed more
  than the 1 s timeout under the CPU limit, which restarted Silo for no reason.

## How to test

The manifests are templates of the Helm chart in the `catdevops26-helm` repository. After a deployment all Pods must be `1/1` and `RESTARTS` must not grow:

```bash
kubectl -n ns-catatonics-staging get pods
kubectl -n ns-catatonics-staging describe pod -l app=reddit-api | grep -E "Liveness|Readiness|Startup"
```

### Endpoints

```bash
kubectl -n ns-catatonics-staging port-forward svc/reddit-api 9911:8081   # separate terminal
curl -i http://localhost:9911/healthz   # 200 ok
curl -i http://localhost:9911/readyz    # 200 ok
```

### Database failover

The API stays in the Service during a database outage. Delete the primary Pod while requests are running:

```bash
kubectl -n ns-catatonics-staging get cluster cluster-postgresql                 # PRIMARY column
kubectl -n ns-catatonics-staging delete pod <primary Pod> --grace-period=0 --force
kubectl -n ns-catatonics-staging get pods -l app=reddit-api                     # stays 2/2 ready
kubectl -n ns-catatonics-staging get cluster cluster-postgresql                 # the other instance becomes primary
```

Expected result:

1. `reddit-api` stays `1/1`, `RESTARTS` does not change and the Service keeps its endpoints.
2. Requests that need the database fail after at most 5 s until the operator has promoted the replica, then work again at once.
