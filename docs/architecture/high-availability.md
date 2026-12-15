# High availability

How the application keeps working when a Pod is lost, and what we tested. Staging (`ns-catatonics-staging`) and production
(`ns-catatonics-prod`) use the same Helm chart ([catdevops26-helm](https://gitlab.cs.ut.ee/devops/teams/catatonics/catdevops26-helm)),
so everything here applies to both. Since 2026-12-10 Chaos Mesh kills one random Pod in production every 15 minutes.

- **Tested**: we did it and measured the result, see [Tests](#tests).
- **Predicted**: what we expect from how Kubernetes and the components work. Not tried.

Times are local time (Europe/Tallinn).

## What runs and how a lost Pod is replaced

| Component            | Kind and copies                                            | When one Pod is lost                                                                          | Status |
|----------------------|------------------------------------------------------------|-----------------------------------------------------------------------------------------------|--------|
| `reddit-api`         | Deployment, 2 replicas                                     | The other replica serves all requests, the new Pod is ready after about 1 minute              | Tested |
| `reddit-app` (nginx) | Deployment, 2 replicas                                     | The other replica serves all requests                                                         | Tested |
| `reddit-keycloak`    | Deployment, 2 replicas, one Infinispan cluster             | The other replica serves logins, the sessions are shared                                      | Tested |
| PostgreSQL           | CloudNativePG `Cluster` `cluster-postgresql`, 2 instances  | Primary lost: the operator promotes the standby within 7-30 s. Standby lost: nothing visible  | Tested |
| RabbitMQ             | Deployment, 1 replica, no volume                           | Live updates stop for about 15 s until the new Pod is up, REST keeps working                  | Tested |
| Silo                 | StatefulSet, 1 replica, Longhorn volume (3 copies of data) | Images cannot be read or uploaded for about 30 s, until the volume is attached to the new Pod | Tested |

The replicas are spread over nodes and protected by PodDisruptionBudgets, see [disruption-budgets.md](../cicd/disruption-budgets.md).

### Database

- **CloudNativePG** is the Postgres operator that the course installed in the cluster (version 1.22). It runs the databases `reddit`
  (`reddit-api`) and `keycloak` in one cluster of two instances: a primary and a standby on another node, each on its own Longhorn volume.
  The applications connect only to the Service `cluster-postgresql-rw`, which always points to the primary.
- **Failover.** When the primary is lost, the operator promotes the standby and moves `cluster-postgresql-rw` to it.
  The old primary comes back as the new standby.
- **Synchronous replication** (`minSyncReplicas: 0`, `maxSyncReplicas: 1`). A commit returns only after the standby has the change,
  so a failover loses no committed write. While the standby is missing, the operator drops the requirement and writes go on.
- **PostgreSQL 16**, not 18 as in local docker-compose: operator 1.22 supports PostgreSQL up to 16.
- **`reddit-api` during a failover.** The readiness probe does not check the database, so both replicas stay in the Service.
  A request without a free database connection fails after 5 s (`spring.datasource.hikari.connection-timeout`), and broken connections
  are replaced as soon as the new primary answers. Details in [health-checks.md](health-checks.md).

### Live updates

Every `reddit-api` replica relays the WebSocket subscriptions of its browsers to RabbitMQ (STOMP broker relay) and publishes events there,
so a browser connected to any replica gets the events of all replicas. More in [realtime.md](realtime.md).

RabbitMQ has one replica on purpose: the topics keep no data, and two brokers that are not clustered would each get only part of the
connections. The Deployment uses `strategy: Recreate` for the same reason. While RabbitMQ is down, an event is not sent (the post or vote
itself is saved), and the browsers reload the post list after they reconnect.

### Sessions

`reddit-api` has no sessions: every request carries a Keycloak JWT. The login session lives in Keycloak. Both Keycloak replicas form one
Infinispan cluster (discovery through the database) and Keycloak 26 also stores user sessions in the database, so no Keycloak Pod is the
only owner of a session. More in [sessions.md](sessions.md).

### Images and other files

Uploaded images are in Silo (S3 compatible), their metadata in the database. `reddit-api` and the frontend keep no files on local disk.
Silo runs as one replica: a replicated setup (distributed mode with at least four drives) was not built. Longhorn keeps three copies of the volume,
so the data survives the loss of a node, but the images are not available until Silo runs again.

## Tests

### How we tested

- In **staging**, where Chaos Mesh does not run, so every error can be linked to our action.
- A script sent about 5 requests per second each to `GET /api/v1/posts?limit=5` (API and database) and `GET /` (frontend) during the tests,
  with a 5 s timeout, and logged the status code of every request.
- Before and after the tests we compared all posts, image keys and votes in the database.
- A Pod was killed like Chaos Mesh does it: `kubectl delete pod <name> --grace-period=0 --force` (no preStop, no graceful shutdown).
  Test 1 used a normal `kubectl delete pod`.
- During the tests a user was logged in, voted and watched a second browser tab.

### Results

| #  | Date       | What was lost                                        | Requests that failed                             | Other results                                                                                                         |
|----|------------|------------------------------------------------------|--------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------|
| 1  | 2026-12-14 | `reddit-api` Pod, normal delete                      | 0                                                | New Pod ready after 66 s                                                                                              |
| 2  | 2026-12-14 | `reddit-api` Pod, forced                             | 2 API requests (`502`) within 0.6 s              | The browsers reconnected to the other replica, votes went on                                                          |
| 3  | 2026-12-14 | `reddit-app` Pod, forced                             | 0                                                |                                                                                                                       |
| 4a | 2026-12-14 | PostgreSQL primary, forced                           | 47 API requests in 39 s (41 × `503`, 6 timeouts) | Failover took about 30 s. All data kept. Readiness still checked the database and Hikari waited up to 30 s            |
| 4b | 2026-12-15 | PostgreSQL primary, forced (after the changes of 4a) | 3 API requests in 5 s (1 × `500`, 2 timeouts)    | Failover took about 7 s. Both API replicas stayed ready. All data kept, a vote after the failover was saved           |
| 5  | 2026-12-14 | both Keycloak Pods, one after the other              | 0                                                | The user stayed logged in after a page reload each time                                                               |
| 6  | 2026-12-14 | RabbitMQ Pod, forced                                 | 0                                                | Broker down for 15 s. One vote in that time was saved without a live update, the next vote was shown in the other tab |
| 7  | 2026-12-14 | Silo Pod, forced                                     | 0 (the script does not load images)              | Images missing for about 34 s while the volume moved to another node, then back                                       |
| 8  | 2026-12-10 | nothing, two tabs on different `reddit-api` replicas | -                                                | Votes handled by either replica reached both tabs (live updates across replicas)                                      |

After all tests the posts, images and votes in the database were the same as before.

The two changes between test 4a and 4b, both in `reddit-api`: the readiness probe no longer checks the database (removes the `503`
and the 9 s until the API was ready again), and Hikari gives up after 5 s instead of 30 s. The faster failover itself (7 s instead of
30 s) is not caused by them: the time the operator needs to notice a lost primary differs between runs.

### Seen in production

- Chaos Mesh kills one random Pod every 15 minutes. By 2026-12-15 the PostgreSQL cluster had moved to timeline 41,
  so the operator had promoted a new primary about 40 times. The incidents are logged in [phase-4-incidents.md](../analysis/phase-4-incidents.md).
- **2026-12-15 about 10:00-10:09: most nodes of the course cluster became `NotReady` at the same time**, in both namespaces.
  In staging the nodes of both PostgreSQL instances were affected, so there was no standby to promote: the operator failed over only at 10:05,
  when Kubernetes evicted the Pods from the unreachable nodes, and the new Pod waited 2 more minutes for its Longhorn volume.
  A deploy that ran at that time timed out and was rolled back automatically.

## Predictions and limits

- **One node lost** (predicted): the Pods on it are marked not ready within about a minute and leave the Services, the replicas on other nodes
  take the traffic, PostgreSQL fails over if the primary was there. Kubernetes evicts the Pods from the node after 5 minutes
  (default `tolerationSeconds` 300) and starts them elsewhere; Silo and RabbitMQ are down until then if they were on that node.
- **Many nodes lost at once** (seen on 2026-12-15): two replicas do not help when the nodes of both are gone.
- **RabbitMQ and Silo** are single points of failure for live updates and images. Neither breaks the REST API or loses data.
- **Namespace deletion** deletes the PVCs and with them all data. There is no backup (predicted).
- **Write availability during a failover**: requests that write fail until the new primary is up (tested: 5 s, failover 7-30 s).
  The browser shows an error and the user has to try again; nothing retries automatically.

## Repeating the tests

```bash
kubectl -n ns-catatonics-staging get cluster cluster-postgresql                          # PRIMARY column
kubectl -n ns-catatonics-staging delete pod <primary Pod> --grace-period=0 --force
kubectl -n ns-catatonics-staging get pods -w
kubectl -n ns-catatonics-staging get events --sort-by=.lastTimestamp | grep -E 'FailingOver|FailoverTarget'
```

Synchronous replication: the standby has `sync_state` `quorum`.

```bash
kubectl -n ns-catatonics-staging exec <primary Pod> -c postgres -- psql -U postgres -c "select application_name, sync_state from pg_stat_replication"
```
