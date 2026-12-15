# Phase 3 – State Inventory and Pre-mortem

This page lists every piece of state of the application and what happens to it in four failure cases.
It was written in phase 3 for `ns-catatonics-staging` and **updated in week 13** (phase 4): the databases moved to a CloudNativePG cluster,
the live updates to RabbitMQ, and `reddit-api`, `reddit-app` and Keycloak run with 2 replicas, in staging and in `ns-catatonics-prod`.
The phase 3 version is in the git history. Week 13 tests: [high-availability.md](../architecture/high-availability.md#tests).

- **T** (tested): we did it in the cluster and checked the result. The date is in [Tests](#tests).
- **P** (predicted): what we expect from how Kubernetes, Longhorn and the application work. Not tried.

The failure cases:

- **Pod deletion**: the Pod is deleted or crashes, its controller creates a new one.
- **2 replicas**: the component that owns the state runs with 2 replicas (since week 13: `reddit-api`, `reddit-app`, Keycloak, PostgreSQL).
- **Node loss**: the node with the Pod becomes unreachable.
- **Namespace deletion**: the namespace and everything in it is deleted, then we deploy again.

## State table

| #  | State                                                                                                                    | Where it lives                                                                                              | Copies                                                             | Pod deletion                                                                                                      | 2 replicas                                                                 | Node loss                                                           | Namespace deletion                           |
|----|--------------------------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------|---------------------------------------------------------------------|----------------------------------------------|
| 1  | Posts, votes, subreddits, image metadata                                                                                 | CloudNativePG cluster `cluster-postgresql`, database `reddit`, PVCs `cluster-postgresql-1`, `-2` (Longhorn) | 2 instances (synchronous replication), each with 3 Longhorn copies | Yes, failover to the standby in 7-30 s **T** (12)                                                                 | Yes, primary and standby **T**                                             | Yes, failover to the instance on another node **P** (2)             | No **P** (3)                                 |
| 2  | Users, passwords, realm settings, Keycloak sessions                                                                      | same cluster, database `keycloak`                                                                           | as 1                                                               | Yes **T** (12)                                                                                                    | Yes **T**                                                                  | Yes **P** (2)                                                       | No **P** (3)                                 |
| 3  | Uploaded images                                                                                                          | Silo `silo`, PVC `silo-data-silo-0` (Longhorn)                                                              | 3 (Longhorn)                                                       | Yes, about 30 s without images **T**                                                                              | No **P** (1)                                                               | Data yes, service down until the Pod runs on another node **P** (2) | No **P** (3)                                 |
| 4  | Live updates: WebSocket connections and subscriptions                                                                    | connections in the `reddit-api` Pods, subscriptions in RabbitMQ (`rabbitmq`, memory only)                   | 1                                                                  | `reddit-api` Pod: client reconnects **T**. RabbitMQ Pod: no live updates for about 15 s, then reconnect **T** (4) | `reddit-api`: yes, events reach all replicas **T** (5). RabbitMQ: no **P** | No, client reconnects **P**                                         | No, client reconnects **P**                  |
| 5  | Login in the browser (access and refresh token)                                                                          | browser memory (`keycloak-js`), Keycloak SSO cookie                                                         | 1 per browser                                                      | Yes **T** (6)                                                                                                     | Yes **T** (6)                                                              | Yes **P** (6)                                                       | No **P** (6)                                 |
| 6  | Keycloak caches and sessions in memory                                                                                   | memory of both `reddit-keycloak` Pods, one Infinispan cluster                                               | 2                                                                  | Yes, the other Pod has them **T**                                                                                 | Yes **T** (7)                                                              | Yes **P**                                                           | No, rebuilt from DB **P**                    |
| 7  | Secret `reddit-secrets` (Keycloak admin, Silo and RabbitMQ credentials) and the basic-auth Secrets of the database roles | Kubernetes API (etcd), source: GitLab CI/CD variables                                                       | etcd + GitLab                                                      | Yes **T**                                                                                                         | Yes **T**                                                                  | Yes **P**                                                           | Recreated by the next CI deploy **P** (8)    |
| 8  | ConfigMaps (`reddit-config`, `keycloak-config`, realm, nginx, RabbitMQ plugins)                                          | Kubernetes API (etcd), source: git                                                                          | etcd + git                                                         | Yes **T**                                                                                                         | Yes **T**                                                                  | Yes **P**                                                           | Recreated by the next CI deploy **P** (8)    |
| 9  | Secret `reddit-tls` (TLS certificate)                                                                                    | Kubernetes API (etcd), created by cert-manager                                                              | etcd                                                               | Yes **T**                                                                                                         | Yes **P**                                                                  | Yes **P**                                                           | Requested again from Let's Encrypt **P** (9) |
| 10 | Secret `gitlab-registry` (image pull token)                                                                              | Kubernetes API (etcd), created by hand                                                                      | etcd                                                               | Yes **T**                                                                                                         | Yes **P**                                                                  | Yes **P**                                                           | No, a new deploy token is needed **P** (10)  |
| 11 | CI ServiceAccount, Role, RoleBinding                                                                                     | Kubernetes API (etcd), `infra/k8s-bootstrap/cicd-rbac.yaml` (`cicd-rbac-prod.yaml`), applied by hand        | etcd + git                                                         | Yes **T**                                                                                                         | -                                                                          | Yes **P**                                                           | No, CI cannot deploy any more **P** (10)     |
| 12 | Container images                                                                                                         | GitLab container registry                                                                                   | outside the cluster                                                | Yes **T**                                                                                                         | Yes **T**                                                                  | Yes **P**                                                           | Yes **P**                                    |
| 13 | Metric counters (`reddit.posts.created`, `reddit.votes.cast`, HTTP requests)                                             | memory of the `reddit-api` Pods, scraped by the course VictoriaMetrics                                      | 1 per Pod, history in VictoriaMetrics                              | Counter starts from 0 **P** (11)                                                                                  | One series per Pod, sum them **P** (11)                                    | Counter starts from 0 **P**                                         | History stays in VictoriaMetrics **P**       |
| 14 | Container logs                                                                                                           | node disk (kubelet)                                                                                         | 1                                                                  | Only `--previous` of the last crash **P**                                                                         | Yes, per Pod **P**                                                         | No **P**                                                            | No **P**                                     |
| 15 | Container file systems (Tomcat upload temp files, `/opt/keycloak/data`, nginx temp)                                      | writable layer of the container                                                                             | 1                                                                  | No, nothing needed **P**                                                                                          | Yes **P**                                                                  | No, nothing needed **P**                                            | No, nothing needed **P**                     |
| 16 | Certificates and replication user of PostgreSQL (`cluster-postgresql-ca`, `-server`, `-replication`)                     | Kubernetes API (etcd), created by the CloudNativePG operator                                                | etcd                                                               | Yes **T**                                                                                                         | Yes **T**                                                                  | Yes **P**                                                           | Created again by the operator **P**          |

Notes:

1. **Silo with 2 replicas.** A StatefulSet with 2 replicas creates `silo-1` with its own new, empty PVC. The two copies do not replicate,
   and the Service sends requests to both, so half of the requests see other data (seen by mistake on 2026-11-18, see [Tests](#tests)).
   Silo with several copies needs distributed mode. That is not done.
2. **Node loss.** Longhorn keeps 3 copies of each volume on different nodes, so the data survives. The two PostgreSQL instances run on
   different nodes, and the operator promotes the standby when the primary is lost. A Pod on an unreachable node is evicted only after
   about 5 minutes (default `tolerationSeconds` 300); until then Silo and RabbitMQ are down if they were on that node.
   Seen on 2026-12-15: when most nodes of the cluster became `NotReady` at once, the nodes of both PostgreSQL instances were affected
   and the database was unavailable for about 5 minutes.
3. **Namespace deletion deletes the PVCs**, Longhorn then deletes the volumes. All posts, users and images are lost. There is no backup.
   The PostgreSQL PVCs are also deleted together with the `Cluster` object, for example by `helm uninstall`.
4. **RabbitMQ Pod deletion.** Events sent while RabbitMQ is down are lost (the post or vote itself is saved). `reddit-api` and the browsers
   reconnect on their own, and the browsers reload the post list after reconnecting, so the list is correct again.
5. **WebSocket with 2 replicas.** Every `reddit-api` replica forwards the subscriptions of its browsers to RabbitMQ and publishes the events there
   (STOMP broker relay, `WebsocketConfig.java`), so a vote handled by Pod A reaches the browsers connected to Pod B. Until week 13 each Pod had
   its own in-memory broker and this failed.
6. **Login.** See [Sessions](#sessions).
7. **Keycloak with 2 replicas.** Keycloak 26 (`start` mode) finds the other Keycloak Pod through the database (JDBC_PING) and shares its caches
   with it (`ISPN000094: Received new cluster view ... (2)` in the log).
8. **Secrets and ConfigMaps after namespace deletion.** The deploy job creates them again from the CI variables and the Helm chart.
   The operator sets the database role passwords from the Secrets, so the passwords are no longer fixed at the first start of the database.
   Only possible after the CI access is restored (note 10).
9. **`reddit-tls`.** cert-manager requests a new certificate. Let's Encrypt allows 5 certificates for the same host per week,
   so repeated namespace deletions could leave the site without HTTPS for days.
10. **Hand-made objects.** The namespace itself, the quota and the CI kubeconfig come from the course admins.
    After a namespace deletion we have to apply `infra/k8s-bootstrap/cicd-rbac.yaml` (production: `cicd-rbac-prod.yaml`) again,
    put a new token into the CI variable `KUBECONFIG_B64` and create a new GitLab deploy token for `gitlab-registry` (GitLab shows the token only once).
11. **Metric counters** start from 0 in a new Pod. VictoriaMetrics `rate()` and `increase()` handle counter resets, so the graphs stay correct.
    With 2 replicas every Pod has its own series, so dashboards sum them. The gauge `reddit.posts.existing` is read from the database by every
    Pod, so it has to be shown with `max`, not `sum`.
12. **Database Pod deletion.** Tested by killing the primary: the standby was promoted after about 30 s (2026-12-14) and 7 s (2026-12-15),
    `reddit-api` failed requests only during that time (3 requests in 5 s on 2026-12-15), and all data was kept.

## Sessions

- `reddit-api` has no server-side sessions (`SessionCreationPolicy.STATELESS` in `SecurityConfig.java`).
  Every request carries a Keycloak access token (JWT). The API checks its signature with the public keys of the realm,
  so any `reddit-api` Pod can serve any request.
- The browser (`keycloak-js`) keeps the access and refresh token only in memory.
  After a page reload it asks Keycloak in a hidden iframe (`check-sso`) whether the user is still logged in.
  Keycloak answers from its SSO session, identified by a cookie.
- The SSO session lives in Keycloak: in the shared Infinispan cache of both replicas and, because persistent user sessions are on by
  default in Keycloak 26, in the database `keycloak`.
- Realm defaults: access token 5 minutes, SSO session idle 30 minutes, max 10 hours.

| Event                                     | What happens                                                                                                                     |
|-------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------|
| `reddit-api` Pod replaced                 | Nothing for REST requests. The WebSocket closes and reconnects after 5 seconds **T**                                             |
| 2 `reddit-api` replicas                   | REST and live updates work **T** (note 5)                                                                                        |
| `reddit-keycloak` Pod replaced            | The other replica serves logins and refreshes, the user stays logged in **T** (both Pods killed one after the other, 2026-12-14) |
| Database failover                         | Logins and token refreshes fail until the standby is promoted (7-30 s). Issued tokens keep working **P**                         |
| Keycloak database lost (PVC or namespace) | **All sessions and all users are gone.** The realm is imported again with new signing keys, so old tokens are rejected **P**     |

## Items that failed at 2 replicas in phase 3

| Item                              | Phase 3                                                                 | Week 13                                                                                            |
|-----------------------------------|-------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------|
| Live updates (WebSocket broker)   | In-memory broker per Pod: with 2 replicas part of the users miss events | RabbitMQ as STOMP broker relay, events reach all replicas **T**. RabbitMQ itself runs as 1 replica |
| `reddit-db`, `reddit-keycloak-db` | Two StatefulSets with 1 replica each, no replication                    | One CloudNativePG cluster with 2 instances and synchronous replication, failover tested **T**      |
| Silo                              | 1 replica, Longhorn keeps 3 copies                                      | Unchanged: 1 replica. Losing the Pod means about 30 s without images **T**, no data loss           |

## Tests

| Date       | Test                                                                                                                                     | Result                                                                                                                                   |
|------------|------------------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------|
| 2026-11-18 | Registered a user, created a post with an image, voted. Deleted `reddit-db-0`, `reddit-keycloak-db-0`, `silo-0` and the `reddit-api` Pod | All Pods came back `1/1` with the same PVCs. Post, image and vote were there, login with the same user worked                            |
| 2026-11-18 | Pod deletion of `reddit-api` and `reddit-keycloak` during deploys (`rollout restart`)                                                    | Secrets, ConfigMaps, TLS certificate, pull secret and images were used again without changes                                             |
| 2026-11-18 | Two Silo Pods behind the Service `silo` by mistake (old Deployment and new StatefulSet, different keys)                                  | Image uploads failed with `InvalidAccessKeyId` for part of the requests. Shows what happens to state at 2 replicas without replication   |
| 2026-12-10 | Two browser tabs on different `reddit-api` replicas, votes handled by both replicas                                                      | Every vote reached both tabs (live updates through RabbitMQ)                                                                             |
| 2026-12-14 | Under a steady request load: `reddit-api`, `reddit-app`, both Keycloak Pods, the PostgreSQL primary, RabbitMQ and Silo killed one by one | Results per Pod in [high-availability.md](../architecture/high-availability.md#tests). Posts, images and votes the same before and after |
| 2026-12-15 | PostgreSQL primary killed again after readiness and Hikari changes                                                                       | Failover 7 s, 3 failed API requests in 5 s, data kept                                                                                    |

Commands of the first test:

```bash
kubectl delete pod reddit-db-0 reddit-keycloak-db-0 silo-0
kubectl delete pod -l app=reddit-api
kubectl get pods -w
kubectl get pvc
```
