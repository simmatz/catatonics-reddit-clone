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

| Endpoint   | Checks                                          | Success    | Failure                       | Used by                    |
|------------|-------------------------------------------------|------------|-------------------------------|----------------------------|
| `/healthz` | Nothing, only that the application answers      | `200` `ok` | none, the Pod does not answer | startup and liveness probe |
| `/readyz`  | Database connection (`Connection.isValid`, 1 s) | `200` `ok` | `503` `database not ready`    | readiness probe            |

Design decisions:

- **`/healthz` has no dependencies.** If it checked the database, a short database outage would fail the liveness probe of every API Pod
  and all of them would be restarted at once, which cannot fix the database.
- **`/readyz` checks only the database.** Keycloak and Silo are not checked, so an outage there does not take the API out of the Service.
  A Pod that is not ready gets no traffic but keeps running, and becomes ready again on its own when the database is back.
- **The endpoints are not reachable from the internet.** The Ingress forwards only `/api/v1` to the API. The probes talk to the Pod directly.
- The Actuator endpoints (`/actuator/health/*`) still exist, but no probe uses them.

## Probes of the workloads

| Workload             | Startup                      | Readiness                  | Liveness                |
|----------------------|------------------------------|----------------------------|-------------------------|
| `reddit-api`         | `GET /healthz` (up to 300 s) | `GET /readyz`, timeout 3 s | `GET /healthz`          |
| `reddit-app` (nginx) | none                         | `GET /`                    | `GET /`                 |
| `reddit-keycloak`    | `GET /auth/health/started`   | `GET /auth/health/ready`   | `GET /auth/health/live` |
| `reddit-db`          | none                         | `pg_isready`               | `pg_isready`            |
| `reddit-keycloak-db` | none                         | `pg_isready`               | `pg_isready`            |
| `silo`               | none                         | `silo healthcheck ready`   | `silo healthcheck live` |

Notes:

- The startup probe of `reddit-api` and `reddit-keycloak` allows 30 failures with a period of 10 s. This covers the slow start
  (Liquibase migrations, Keycloak initialisation), and liveness cannot kill the application during that time.
- PostgreSQL has no separate "alive but not ready" state, so both probes run `pg_isready`. They differ in tolerance:
  the liveness probe has a longer period and a higher failure threshold, because a restart is more expensive than a pause in traffic.
- `silo healthcheck live` touches no external system. `ready` additionally checks KMS and etcd if they are configured.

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

### Database outage

For this test forward to the Pod and not to the Service, because a Pod that is not ready has no Service endpoint:

```bash
kubectl -n ns-catatonics-staging port-forward deployment/reddit-api 9911:8081   # separate terminal
kubectl -n ns-catatonics-staging get pods -w                                      # separate terminal

kubectl -n ns-catatonics-staging scale statefulset/reddit-db --replicas=0
curl -i http://localhost:9911/readyz    # 503
curl -i http://localhost:9911/healthz   # 200
kubectl -n ns-catatonics-staging get pods
kubectl -n ns-catatonics-staging get endpoints reddit-api

kubectl -n ns-catatonics-staging scale statefulset/reddit-db --replicas=1
```

Expected result:

1. `/readyz` answers `503`, `/healthz` keeps answering `200`.
2. `reddit-api` shows `0/1`, its `RESTARTS` value does not change and the Service has no endpoint.
3. When the database is back, `reddit-api` becomes `1/1` again without manual action.

The database uses an `emptyDir` volume, so scaling it to 0 deletes its data. The schema is created again by Liquibase on the next start of the API.
