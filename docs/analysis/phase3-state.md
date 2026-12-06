# Phase 3 – State Inventory and Pre-mortem

This page lists every piece of state of the application in the Kubernetes namespace `ns-catatonics-staging`
and what happens to it in four failure cases.

- **T** (tested): we did it in the cluster and checked the result. The date is in [Tests](#tests).
- **P** (predicted): what we expect from how Kubernetes, Longhorn and the application work. Not tried.

The failure cases:

- **Pod deletion**: the Pod is deleted or crashes, its controller creates a new one.
- **2 replicas**: the Deployment or StatefulSet that owns the state is scaled to 2.
- **Node loss**: the node with the Pod becomes unreachable.
- **Namespace deletion**: the namespace and everything in it is deleted, then we deploy again.

## State table

| #  | State                                                                               | Where it lives                                                                     | Copies                                         | Pod deletion                              | 2 replicas                    | Node loss                                           | Namespace deletion                           |
|----|-------------------------------------------------------------------------------------|------------------------------------------------------------------------------------|------------------------------------------------|-------------------------------------------|-------------------------------|-----------------------------------------------------|----------------------------------------------|
| 1  | Posts, votes, subreddits, image metadata                                            | Postgres `reddit-db`, PVC `postgres-data-reddit-db-0` (Longhorn)                   | 3 (Longhorn replicas, StorageClass `longhorn`) | Yes **T**                                 | No **P** (1)                  | Data yes, service down until node is back **P** (2) | No **P** (3)                                 |
| 2  | Users, passwords, realm settings, Keycloak sessions                                 | Postgres `reddit-keycloak-db`, PVC `postgres-data-reddit-keycloak-db-0` (Longhorn) | 3 (Longhorn)                                   | Yes **T**                                 | No **P** (1)                  | Data yes, service down until node is back **P** (2) | No **P** (3)                                 |
| 3  | Uploaded images                                                                     | Silo `silo`, PVC `silo-data-silo-0` (Longhorn)                                     | 3 (Longhorn)                                   | Yes **T**                                 | No **P** (1)                  | Data yes, service down until node is back **P** (2) | No **P** (3)                                 |
| 4  | Live updates: open WebSocket connections and subscriptions                          | memory of the `reddit-api` Pod (Spring in-memory STOMP broker)                     | 1                                              | No, client reconnects **P** (4)           | No **P** (5)                  | No, client reconnects **P**                         | No, client reconnects **P**                  |
| 5  | Login in the browser (access and refresh token)                                     | browser memory (`keycloak-js`), Keycloak SSO cookie                                | 1 per browser                                  | Yes **P** (6)                             | Yes **P** (6)                 | Yes **P** (6)                                       | No **P** (6)                                 |
| 6  | Keycloak caches                                                                     | memory of the `reddit-keycloak` Pod                                                | 1                                              | No, rebuilt from DB **P**                 | Yes **P** (7)                 | No, rebuilt from DB **P**                           | No, rebuilt from DB **P**                    |
| 7  | Secret `reddit-secrets` (DB passwords, Keycloak admin, Silo keys)                   | Kubernetes API (etcd), source: GitLab CI/CD variables                              | etcd + GitLab                                  | Yes **T**                                 | Yes **P**                     | Yes **P**                                           | Recreated by the next CI deploy **P** (8)    |
| 8  | ConfigMaps (`reddit-config`, `keycloak-config`, realm, DB init, nginx)              | Kubernetes API (etcd), source: git                                                 | etcd + git                                     | Yes **T**                                 | Yes **P**                     | Yes **P**                                           | Recreated by the next CI deploy **P** (8)    |
| 9  | Secret `reddit-tls` (TLS certificate)                                               | Kubernetes API (etcd), created by cert-manager                                     | etcd                                           | Yes **T**                                 | Yes **P**                     | Yes **P**                                           | Requested again from Let's Encrypt **P** (9) |
| 10 | Secret `gitlab-registry` (image pull token)                                         | Kubernetes API (etcd), created by hand                                             | etcd                                           | Yes **T**                                 | Yes **P**                     | Yes **P**                                           | No, a new deploy token is needed **P** (10)  |
| 11 | CI ServiceAccount, Role, RoleBinding                                                | Kubernetes API (etcd), `infra/k8s-bootstrap/cicd-rbac.yaml`, applied by hand       | etcd + git                                     | Yes **T**                                 | -                             | Yes **P**                                           | No, CI cannot deploy any more **P** (10)     |
| 12 | Container images                                                                    | GitLab container registry                                                          | outside the cluster                            | Yes **T**                                 | Yes **P**                     | Yes **P**                                           | Yes **P**                                    |
| 13 | Metric counters (`reddit.posts.created`, `reddit.votes.cast`, HTTP requests)        | memory of the `reddit-api` Pod, scraped by the course VictoriaMetrics              | 1 in the Pod, history in VictoriaMetrics       | Counter starts from 0 **P** (11)          | Yes, one series per Pod **P** | Counter starts from 0 **P**                         | History stays in VictoriaMetrics **P**       |
| 14 | Container logs                                                                      | node disk (kubelet)                                                                | 1                                              | Only `--previous` of the last crash **P** | Yes, per Pod **P**            | No **P**                                            | No **P**                                     |
| 15 | Container file systems (Tomcat upload temp files, `/opt/keycloak/data`, nginx temp) | writable layer of the container                                                    | 1                                              | No, nothing needed **P**                  | Yes **P**                     | No, nothing needed **P**                            | No, nothing needed **P**                     |

Notes:

1. **Databases and Silo with 2 replicas.** A StatefulSet with 2 replicas creates a second Pod (`reddit-db-1`, `silo-1`)
   with its own new, empty PVC. The two copies do not replicate. The Service sends requests to both Pods,
   so half of the requests see other data. Postgres or Silo with several copies need replication set up
   (for example a Postgres operator, or Silo in distributed mode). That is not done.
2. **Node loss and StatefulSets.** Longhorn keeps 3 copies of each volume on different nodes, so the data survives.
   But Kubernetes does not start a StatefulSet Pod on another node while the old Pod is not confirmed gone,
   because two Pods with the same name and volume must never run at the same time. The database stays down until the node
   comes back or an administrator force-deletes the Pod. The Deployments (`reddit-api`, `reddit-app`, `reddit-keycloak`)
   are recreated on another node after about 5 minutes (default `tolerationSeconds` 300).
3. **Namespace deletion deletes the PVCs**, Longhorn then deletes the volumes (the usual reclaim policy `Delete`,
   we cannot read the PersistentVolumes to check). All posts, users and images are lost. There is no backup.
4. **WebSocket and Pod deletion.** The connection closes. `PostLiveService` reconnects every 5 seconds and then reloads the post list,
   so events sent during the gap are not shown, but the list is correct again.
5. **WebSocket with 2 replicas.** Each `reddit-api` Pod has its own in-memory broker (`registry.enableSimpleBroker` in
   `WebsocketConfig.java`). A vote handled by Pod A is broadcast only to browsers connected to Pod A.
   Browsers connected to Pod B see the new number only after a reload.
6. **Login.** See [Sessions](#sessions).
7. **Keycloak with 2 replicas.** All data is in the shared database. Keycloak 26 (`start` mode) finds the other Keycloak Pods through the database
   (JDBC_PING) and shares its caches with them. Not tried, and it needs 400m more CPU limit (quota allows it: 1500m used of 2000m).
8. **Secrets and ConfigMaps after namespace deletion.** The deploy job creates them again from the CI variables and the Helm chart (until week 12: `deploy-k8s.sh`).
   The DB passwords in the CI variables must not change: Postgres sets them only when the database is created,
   and with persistent volumes the old database stays. Only possible after the CI access is restored (note 10).
9. **`reddit-tls`.** cert-manager requests a new certificate. Let's Encrypt allows 5 certificates for the same host per week,
   so repeated namespace deletions could leave the site without HTTPS for days.
10. **Hand-made objects.** The namespace itself, the quota and the CI kubeconfig come from the course admins.
    After a namespace deletion we have to apply `infra/k8s-bootstrap/cicd-rbac.yaml` again, put a new token into the CI variable `KUBECONFIG_B64`
    and create a new GitLab deploy token for `gitlab-registry` (GitLab shows the token only once).
11. **Metric counters** start from 0 in a new Pod. VictoriaMetrics `rate()` and `increase()` handle counter resets, so the graphs stay correct.
    The gauge `reddit.posts.existing` is not affected: it is read from the database again after the start.

## Sessions

**How sessions work now:**

- `reddit-api` has no server-side sessions (`SessionCreationPolicy.STATELESS` in `SecurityConfig.java`).
  Every request carries a Keycloak access token (JWT). The API checks its signature with the public keys of the realm,
  so any `reddit-api` Pod can serve any request.
- The browser (`keycloak-js`) keeps the access and refresh token only in memory.
  After a page reload it asks Keycloak in a hidden iframe (`check-sso`) whether the user is still logged in.
  Keycloak answers from its SSO session, identified by a cookie.
- The SSO session lives in Keycloak. Keycloak 26 stores user sessions in its database (persistent user sessions are on by default),
  so they are in the Longhorn volume of `reddit-keycloak-db`.
- Realm defaults: access token 5 minutes, SSO session idle 30 minutes, max 10 hours.

**Where it breaks:**

| Event                                     | What happens                                                                                                                                                                                                                                     |
|-------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `reddit-api` Pod replaced                 | Nothing for REST requests. The WebSocket closes and reconnects after 5 seconds                                                                                                                                                                   |
| 2 `reddit-api` replicas                   | REST works. **Live updates break**: events reach only browsers connected to the same Pod (note 5)                                                                                                                                                |
| `reddit-keycloak` Pod replaced            | During the 1-3 minutes of Keycloak start, login and token refresh fail. The user stays logged in until the access token expires (max 5 minutes), then API calls get 401 until Keycloak is up. After that the session is loaded from the database |
| `reddit-keycloak-db` Pod replaced         | Keycloak cannot read sessions for a few seconds. Users and data stay (tested), the sessions stay too (predicted)                                                                                                                                 |
| Keycloak database lost (PVC or namespace) | **All sessions and all users are gone.** The realm is imported again with new signing keys, so old tokens are rejected and users must register again                                                                                             |

## Items that fail at 2 replicas

| Item                              | Why acceptable now                                                                                          | What breaks it in phase 4                                                                                                                                                                                                                                                                                   |
|-----------------------------------|-------------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Live updates (WebSocket broker)   | `reddit-api` runs with 1 replica. A lost event is corrected by the next event or the reload after reconnect | Phase 4 requires sessions that survive Pod restarts and replica changes. Our logins already do, but live updates break as soon as `reddit-api` runs with 2 replicas: part of the users miss events. Fix: a shared broker (for example RabbitMQ as STOMP relay) or Postgres `LISTEN/NOTIFY` between the Pods |
| `reddit-db`, `reddit-keycloak-db` | Staging, 1 replica, Longhorn keeps 3 copies of the data. A short downtime when the Pod moves is acceptable  | Only if phase 4 asks to scale the databases: then replication is needed (Postgres operator). Scaling `reddit-api` and Keycloak does not need it, they share the one database                                                                                                                                |
| Silo                              | Staging, 1 replica, Longhorn keeps 3 copies                                                                 | Only if phase 4 asks to scale storage: Silo distributed mode or the course S3 operator                                                                                                                                                                                                                      |

Logins and sessions themselves do not fail at 2 replicas: the API is stateless and Keycloak keeps sessions in its database.

## Tests

| Date       | Test                                                                                                                                     | Result                                                                                                                                 |
|------------|------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------|
| 2026-11-18 | Registered a user, created a post with an image, voted. Deleted `reddit-db-0`, `reddit-keycloak-db-0`, `silo-0` and the `reddit-api` Pod | All Pods came back `1/1` with the same PVCs. Post, image and vote were there, login with the same user worked                          |
| 2026-11-18 | Pod deletion of `reddit-api` and `reddit-keycloak` during deploys (`rollout restart`)                                                    | Secrets, ConfigMaps, TLS certificate, pull secret and images were used again without changes                                           |
| 2026-11-18 | Two Silo Pods behind the Service `silo` by mistake (old Deployment and new StatefulSet, different keys)                                  | Image uploads failed with `InvalidAccessKeyId` for part of the requests. Shows what happens to state at 2 replicas without replication |

Commands of the first test:

```bash
kubectl delete pod reddit-db-0 reddit-keycloak-db-0 silo-0
kubectl delete pod -l app=reddit-api
kubectl get pods -w
kubectl get pvc
```
