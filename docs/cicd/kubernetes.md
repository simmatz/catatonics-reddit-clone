# Kubernetes architecture and deployment

## Architecture

# Kubernetes Architecture & Traffic Flow

This documentation describes the high-level architecture of the Kubernetes cluster for the project

## 1. High-Level Kubernetes Architecture

The entire application is operated within an isolated Kubernetes namespace. The stateless components run as Deployments, PostgreSQL as a CloudNativePG cluster and Silo as a StatefulSet. All components communicate internally via `ClusterIP` services, while external access is centrally controlled through an Ingress. How the components survive the loss of a Pod: [high-availability.md](../architecture/high-availability.md).

### Overview of Kubernetes Resources

| Component            | Type                                                 | Role / Description                                                                                        | Replicas      |
|:---------------------|:-----------------------------------------------------|:----------------------------------------------------------------------------------------------------------|:--------------|
| `reddit`             | Ingress                                              | Entry point for HTTPS traffic: the central Traefik of the cluster routes by path, cert-manager issues TLS | -             |
| `reddit-app`         | Deployment + Service                                 | Angular application served by nginx.                                                                      | 2             |
| `reddit-api`         | Deployment + Service                                 | Spring Boot backend API for posts, votes, media uploads, and real-time updates via WebSockets.            | 2 (prod: 2-5) |
| `reddit-keycloak`    | Deployment + Service                                 | Identity and Access Management / OIDC provider for user authentication and token issuance.                | 2             |
| `cluster-postgresql` | CloudNativePG `Cluster`, Services `-rw`, `-ro`, `-r` | PostgreSQL with the databases `reddit` and `keycloak`: a primary and a synchronous standby.               | 2 instances   |
| `rabbitmq`           | Deployment + Service                                 | STOMP message broker that delivers the live updates of all `reddit-api` replicas.                         | 1             |
| `silo`               | StatefulSet + Service                                | MinIO S3-compatible object storage for uploaded post images.                                              | 1             |

### Configuration & Persistence

* **ConfigMaps**: Store non-sensitive environment variables as well as the NGINX routing configuration for the frontend.
* **Secrets**: Store sensitive credentials (passwords, keys, admin credentials) as well as the TLS certificate.
* **PersistentVolumeClaims**: Created by the CloudNativePG operator for each PostgreSQL instance and by the `volumeClaimTemplates` of the Silo StatefulSet, so data survives pod restarts.

---

## 2. Traffic Flow Through the Infrastructure

All incoming traffic is handled through a single domain. The Ingress routes by path directly to the Services of the frontend, the API and Keycloak (see [What runs in the cluster](#what-runs-in-the-cluster)).

### Traffic Diagram

```mermaid
flowchart TD
    Client(["Client / Browser<br/>(HTTPS)"])

    subgraph Cluster ["Kubernetes namespace"]
        Ingress["Ingress reddit<br/>central Traefik + TLS (cert-manager)"]

        subgraph AppTier ["Deployments, 2 replicas each"]
            App["reddit-app<br/>(nginx + Angular)"]
            Api["reddit-api<br/>(Spring Boot)"]
            Kc["reddit-keycloak<br/>(Infinispan cluster)"]
        end

        subgraph DataTier ["Data"]
            Pg[("cluster-postgresql (CloudNativePG)<br/>primary + synchronous standby<br/>databases reddit, keycloak")]
            Rmq["rabbitmq<br/>(STOMP broker, 1 replica)"]
            Silo[("silo<br/>(S3, 1 replica)")]
        end
    end

    Client -->|"HTTPS 443"| Ingress
    Ingress -->|"/"| App
    Ingress -->|"/api/v1, /api/v1/ws"| Api
    Ingress -->|"/auth/realms/reddit, /auth/resources"| Kc

    Api -->|"JDBC via cluster-postgresql-rw"| Pg
    Kc -->|"JDBC via cluster-postgresql-rw"| Pg
    Api -->|"STOMP 61613"| Rmq
    Api -->|"S3 API 9000"| Silo
    Api -.->|"JWKS (token validation)"| Kc
```

The application runs twice in the course Kubernetes cluster, with the same chart:

- staging: namespace `ns-catatonics-staging`, https://catatonics.kubernetes.devops.cs.ut.ee
- production: namespace `ns-catatonics-prod`, https://catatonics-prod.kubernetes.devops.cs.ut.ee

The examples on this page use staging. In production `reddit-api` also scales automatically, see [autoscaling.md](autoscaling.md).

Deployment to staging is automatic, production is a manual job: every change merged into `main` is deployed with the Helm chart of [catdevops26-helm](https://gitlab.cs.ut.ee/devops/teams/catatonics/catdevops26-helm) ([deployment.md](deployment.md)).
The manifests are templates in that repository. This page describes what runs in the cluster.

## What runs in the cluster

| Component            | Kind                    | Image                                                     | Port               | Storage                         |
|----------------------|-------------------------|-----------------------------------------------------------|--------------------|---------------------------------|
| `cluster-postgresql` | CloudNativePG `Cluster` | `ghcr.io/cloudnative-pg/postgresql:16.16-system-bookworm` | 5432               | Longhorn PVC per instance, 1Gi  |
| `silo`               | StatefulSet             | `pgsty/silo`                                              | 9000               | Longhorn PVC, 2Gi               |
| `rabbitmq`           | Deployment              | `rabbitmq:4.4.1-alpine`                                   | 61613 (STOMP)      | - (`emptyDir`, no data to keep) |
| `reddit-keycloak`    | Deployment              | `quay.io/keycloak/keycloak:26.8`                          | 8080 (9000 health) | -                               |
| `reddit-api`         | Deployment              | our `reddit-api` image                                    | 8081               | -                               |
| `reddit-app`         | Deployment              | our `reddit-app` image (nginx)                            | 80                 | -                               |

Every component has a Service with the same name, type `ClusterIP`. The CloudNativePG operator creates the Services of the database:
`cluster-postgresql-rw` (primary, used by the applications), `-ro` (standby) and `-r` (any instance).
The Services are reachable only inside the cluster; the only way in from outside is the Ingress `reddit`.

How a request travels:

```text
browser -> https://catatonics.kubernetes.devops.cs.ut.ee -> Ingress "reddit" (central Traefik, TLS)
                                                             ├── /api/v1 (also the WebSocket /api/v1/ws) -> Service reddit-api:8081
                                                             ├── /auth/realms/reddit, /auth/resources    -> Service reddit-keycloak:8080
                                                             └── /                                       -> Service reddit-app:80 (nginx, frontend files)
```

The Keycloak admin console and the `master` realm are not routed, so they are not reachable.

The nginx config of the frontend (ConfigMap `reddit-app-nginx`) also proxies `/api/v1` and the public Keycloak paths.
It is only used when testing with `kubectl port-forward svc/reddit-app`; with the Ingress the requests go to the Services directly.

## Storage

PostgreSQL and Silo keep their data on Longhorn volumes (StorageClass `longhorn`, 3 copies on different nodes):

| PVC                    | Pod                    | Created by                                     |
|------------------------|------------------------|------------------------------------------------|
| `cluster-postgresql-1` | `cluster-postgresql-1` | CloudNativePG operator                         |
| `cluster-postgresql-2` | `cluster-postgresql-2` | CloudNativePG operator                         |
| `silo-data-silo-0`     | `silo-0`               | `volumeClaimTemplates` of the Silo StatefulSet |

- Deleting a pod keeps its PVC. The new pod gets the same volume and the same data.
- **The PVCs of PostgreSQL belong to the `Cluster` object** (`ownerReferences`). Deleting the `Cluster` deletes them and all database data:
  this happens with `helm uninstall` and with a `helm rollback` to a revision from before CloudNativePG (week 13).
- Deleting the namespace deletes all data.
- A volume is `ReadWriteOnce`: only one pod may use it at a time. When Silo moves to another node, Longhorn first detaches the volume
  (tested: about 30 s without images).
- The operator sets the passwords of the database roles from the Secrets `reddit-db-migrator`, `reddit-db-app` and `keycloak-db`.
  Pods read a password only when they start, so after a password change `reddit-api` and Keycloak have to be restarted (predicted).
- Keycloak imports the realm only into an empty database, so later changes to `realm-reddit-prod.json` are not applied automatically.

```bash
kubectl get pvc
kubectl get cluster cluster-postgresql
```

## Ingress and TLS

The Ingress is the template `reddit/templates/ingress.yaml` of the chart, the host comes from `values-<env>.yaml`:

- `ingressClassName: traefik`: the cluster has one central Traefik controller.
- Host `catatonics.kubernetes.devops.cs.ut.ee`: the course requires the format `<name>.kubernetes.devops.cs.ut.ee`, other names do not reach the cluster.
- Annotation `cert-manager.io/cluster-issuer: letsencrypt-prod` and the `tls` block: cert-manager creates the Certificate `reddit-tls`,
  proves to Let's Encrypt that we control the host (HTTP-01 check, a short-lived pod `cm-acme-http-solver-*` appears for it),
  stores the certificate in the Secret `reddit-tls` and renews it automatically before it expires.
  The host in `tls` and in `rules` must be the same, without the `tls` block no certificate is requested.

## One-time setup

1. Install `kubectl` and the `kubelogin` plugin (macOS: `brew install kubectl kubelogin`).
2. Put the shared course kubeconfig into `~/.kube/config` (it is on the week 9 course page).
   The first `kubectl` command opens a browser to log in with the University of Tartu account.
3. Make our namespace the default, so `-n` is not needed:

   ```bash
   kubectl config set-context --current --namespace=ns-catatonics-staging
   ```

4. Give the cluster access to our GitLab registry. Create a deploy token in GitLab (Settings -> Repository -> Deploy tokens,
   scope `read_registry` only), then save it as the secret `gitlab-registry`. `read -s` keeps the token out of the shell history:

   ```bash
   read -s TOKEN
   kubectl create secret docker-registry gitlab-registry --docker-server=registry.gitlab.cs.ut.ee --docker-username='<deploy token username>' --docker-password="$TOKEN"
   unset TOKEN
   ```

Check: `kubectl auth can-i create deployments` answers `yes`.

## Where the configuration comes from

The chart is in [catdevops26-helm](https://gitlab.cs.ut.ee/devops/teams/catatonics/catdevops26-helm), folder `reddit/`. Paths below are relative to it.

| Object                                                       | Contains                                                                                | Source                                                                            |
|--------------------------------------------------------------|-----------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------|
| Secret `reddit-secrets`                                      | Keycloak admin, Silo and RabbitMQ credentials                                           | created by the deploy job from the GitLab CI/CD variables, not part of the chart  |
| Secrets `reddit-db-migrator`, `reddit-db-app`, `keycloak-db` | user and password of the database roles (`kubernetes.io/basic-auth`)                    | created by the deploy job from the GitLab CI/CD variables, not part of the chart  |
| Secret `gitlab-registry`                                     | deploy token for pulling our images                                                     | created once by hand (see above)                                                  |
| ConfigMap `rabbitmq`                                         | enabled RabbitMQ plugins (STOMP, Prometheus)                                            | `templates/rabbitmq-configmap.yaml`, the same as `infra/rabbitmq/enabled_plugins` |
| ConfigMap `reddit-keycloak-realm`                            | realm `reddit`                                                                          | `files/realm-reddit-prod.json`, with `https://${APP_HOST}` replaced by the host   |
| ConfigMap `reddit-app-nginx`                                 | nginx config for Kubernetes                                                             | `templates/reddit-app-nginx-configmap.yaml`                                       |
| Secret `reddit-tls`                                          | TLS certificate and key                                                                 | created and renewed by cert-manager                                               |
| everything else                                              | Deployments, StatefulSet, PostgreSQL `Cluster`, Services, Ingress, PodDisruptionBudgets | `templates/`, with values from `values.yaml` and `values-<env>.yaml`              |

## Configuration Management

Kubernetes configuration is managed using ConfigMaps for non-sensitive settings and Secrets for sensitive credentials. This separates environment-specific configuration from application code and container images.

### ConfigMaps

The main application ConfigMap is `reddit-config`, defined in `reddit/templates/reddit-configmap.yaml` of the chart.

It contains the following configuration values:

| Key                                                     | Purpose                                                          |
|---------------------------------------------------------|------------------------------------------------------------------|
| `postgres-db`                                           | PostgreSQL database name (`reddit`).                             |
| `java-tool-options`                                     | JVM memory configuration (`-Xmx384m`).                           |
| `db-host`                                               | PostgreSQL service hostname (`cluster-postgresql-rw`).           |
| `stomp-relay-host`                                      | RabbitMQ service hostname (`rabbitmq`).                          |
| `db-port`                                               | PostgreSQL service port (`5432`).                                |
| `storage-endpoint`                                      | Internal Silo object storage endpoint (`http://silo:9000`).      |
| `storage-bucket`                                        | Object storage bucket (`post-images`).                           |
| `keycloak-issuer-uri`                                   | Public Keycloak issuer URL used for authentication.              |
| `spring-security-oauth2-resourceserver-jwt-jwk-set-uri` | Internal Keycloak endpoint for retrieving JWT verification keys. |
| `cors-allowed-origins`                                  | Allowed frontend origin for cross-origin requests.               |

Kubernetes Deployments reference these values using `configMapKeyRef`.

Additional ConfigMaps are used for specific components:

- `rabbitmq` contains the list of enabled RabbitMQ plugins.
- `reddit-keycloak-realm` contains the production Keycloak realm configuration.
- `reddit-app-nginx` contains the frontend's Kubernetes-specific Nginx configuration.

Helm builds the Keycloak realm ConfigMap from `reddit/files/realm-reddit-prod.json` of the chart.

### Secrets

Sensitive credentials are stored in Kubernetes Secrets in each namespace. `reddit-secrets` contains:

| Key                       | Purpose                                |
|---------------------------|----------------------------------------|
| `keycloak-admin-user`     | Keycloak administrator username.       |
| `keycloak-admin-password` | Keycloak administrator password.       |
| `minio-root-user`         | Object storage administrator username. |
| `minio-root-password`     | Object storage administrator password. |
| `rabbitmq-user`           | RabbitMQ user of `reddit-api`.         |
| `rabbitmq-password`       | RabbitMQ password of `reddit-api`.     |

The database passwords are in three Secrets of type `kubernetes.io/basic-auth` (keys `username` and `password`), one per role:
`reddit-db-migrator` (Liquibase), `reddit-db-app` (the running API) and `keycloak-db`. The CloudNativePG operator sets the role
passwords from them, and the Pods read their password from the same Secret.

During deployment, `scripts/deploy.sh` of `catdevops26-helm` creates or updates these Secrets using credentials supplied through GitLab CI/CD environment variables. The generated Secret is applied to Kubernetes using `kubectl`.

Applications access the required credentials through Kubernetes Secret references, such as `secretKeyRef`, instead of hardcoding passwords in application source code.

Other Kubernetes Secrets include `gitlab-registry`, which provides credentials for pulling private container images, and `reddit-tls`, which contains the TLS certificate and private key managed by cert-manager.

## Deploying again and checking a deploy

All deploys run in GitLab CI, not from a developer computer. To deploy again with the images that run now,
run a new pipeline on `main` of `catdevops26-helm` (Build -> Pipelines -> Run pipeline).

Watch the pods until all are `Running` and `1/1` (Ctrl+C to stop):

```bash
kubectl get pods -w
```

The databases, Silo and the frontend are ready in about 20 seconds. Keycloak and `reddit-api` need 1-3 minutes.
Failed startup or readiness probes of Keycloak in the first minutes and one or two restarts of `reddit-api` are normal.

Releases of the chart (the last one must be `deployed`):

```bash
helm history reddit
```

Ingress and certificate: `ADDRESS` has to be set and the Certificate `READY` has to be `True` (after the first deploy this takes 1-2 minutes):

```bash
kubectl get ingress,certificate
```

The host in `values-<env>.yaml` is the address the browser uses.
The Ingress host, `KC_HOSTNAME`, the token issuer the API expects, CORS and the redirect URIs in the realm are all built from it.

**When the host changes, recreate the Keycloak database**, otherwise Keycloak keeps the old redirect URIs: it imports the realm only into
an empty database. All Keycloak users are lost. Stop Keycloak, recreate the database on the primary, then deploy again (not tested):

```bash
kubectl scale deployment reddit-keycloak --replicas=0
kubectl exec <primary Pod> -c postgres -- psql -U postgres -c 'DROP DATABASE keycloak' -c 'CREATE DATABASE keycloak OWNER keycloak'
```

## Resources and quota

The namespace has the quota `managed-quota`: `limits.cpu` 4, `limits.memory` 8Gi, `requests.cpu` 4, `requests.memory` 8Gi,
`requests.storage` 20Gi (our PVCs use 4Gi).

- Every container must have `requests` and `limits` for CPU and memory, otherwise its pods are not created (`FailedCreate`).
  The quota counts `limits.cpu`, so CPU limits cannot be left out.
- The values were sized from a staging load test.
- With 2 replicas of `reddit-api`, `reddit-app`, Keycloak and PostgreSQL, the CPU limits add up to 2500m and the memory limits
  to 5504Mi, so 1500m CPU and 2688Mi memory are free. The requests add up to 390m CPU and 2720Mi memory, far below the quota.
- That room is needed when a Deployment is updated: the new pod starts before the old one stops, and both have to fit into
  the quota for a moment.
- If `reddit-api` scales up to 5 replicas, a rolling update needs room for a sixth pod: the limits then add up to
  3900m CPU and 8064Mi memory, which still fits, with only 128Mi of memory to spare. Do not update Keycloak at the same
  time as the API is at its maximum.

Current usage:

```bash
kubectl -n ns-catatonics-prod describe resourcequota
kubectl -n ns-catatonics-staging describe resourcequota
```

## Troubleshooting

| Problem                                      | Check                                         | Usual cause                                                                             |
|----------------------------------------------|-----------------------------------------------|-----------------------------------------------------------------------------------------|
| `ImagePullBackOff`, `not found`              | `kubectl describe pod <name>`                 | wrong tag (Digest instead of tag, or no image for that commit)                          |
| `ImagePullBackOff`, `401 Unauthorized`       | `kubectl get secret gitlab-registry`          | wrong or missing deploy token secret                                                    |
| pods not created, `exceeded quota`           | `kubectl get events --sort-by=.lastTimestamp` | the limits do not fit into the quota, see above                                         |
| pod and PVC stay `Pending`                   | `kubectl describe pvc <name>`                 | wrong `storageClassName`, or `requests.storage` of the quota is used up                 |
| `password authentication failed` in the logs | `kubectl logs deploy/reddit-api`              | a database password changed and the Pod still uses the old one, see [Storage](#storage) |
| `CreateContainerConfigError`                 | `kubectl describe pod <name>`                 | a Secret (`reddit-secrets`, `reddit-db-*`, `keycloak-db`) or a ConfigMap is missing     |
| Keycloak stays `0/1` for more than 5 minutes | `kubectl logs deploy/reddit-keycloak`         | database connection or realm import problem                                             |
| `reddit-api` keeps restarting                | `kubectl logs deploy/reddit-api --previous`   | database, Keycloak or Silo not reachable                                                |
| Ingress has no `ADDRESS`                     | `kubectl get ingress`                         | wrong `ingressClassName`                                                                |
| Certificate stays `READY False`              | `kubectl describe certificate reddit-tls`     | wrong issuer name in the annotation, or different hosts in `tls` and `rules`            |
| login says "Invalid redirect uri"            | -                                             | the host changed but the Keycloak database was not recreated                            |

## Start over

Removes everything the chart created. The Secrets created by the deploy job and `gitlab-registry` are not part of the chart and stay,
and so does the secret `reddit-tls`: the certificate is reused instead of requested again (Let's Encrypt limits repeated certificates for the same host).

**This deletes all database data**: the PostgreSQL PVCs belong to the `Cluster` and are deleted with it. Only the Silo PVC stays.

```bash
helm uninstall reddit
```

To delete the images too (cannot be undone):

```bash
kubectl delete pvc silo-data-silo-0
```

Then run the deploy pipeline of `catdevops26-helm` again.
