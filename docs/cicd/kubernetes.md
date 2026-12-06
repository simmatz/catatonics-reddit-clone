# Kubernetes architecture and deployment

## Architecture

# Kubernetes Architecture & Traffic Flow

This documentation describes the high-level architecture of the Kubernetes cluster for the project

## 1. High-Level Kubernetes Architecture

The entire application is operated within an isolated Kubernetes namespace. The architecture follows a classic multi-tier approach where stateless components are managed via Deployments and stateful data is stored via StatefulSets. All components communicate internally via `ClusterIP` services, while external access is centrally controlled through an Ingress.

### Overview of Kubernetes Resources

| Component        | Type                  | Role / Description                                                                                          | Replicas |
|:-----------------|:----------------------|:------------------------------------------------------------------------------------------------------------|:---------|
| `reddit-ingress` | Ingress               | Central entry point for external HTTPS traffic (NGINX Ingress Controller & cert-manager).                   | -        |
| `reddit-app`     | Deployment + Service  | Angular Application served via an NGINX web server. Also acts as a reverse proxy for API and auth requests. | 1        |
| `reddit-api`     | Deployment + Service  | Spring Boot backend API for posts, votes, media uploads, and real-time updates via WebSockets.              | 1        |
| `keycloak`       | Deployment + Service  | Identity and Access Management / OIDC provider for user authentication and token issuance.                  | 1        |
| `reddit-db`      | StatefulSet + Service | PostgreSQL database for core application data.                                                              | 1        |
| `keycloak-db`    | StatefulSet + Service | Dedicated PostgreSQL database for persisting Keycloak configurations, realms, and user data.                | 1        |
| `silo`           | StatefulSet + Service | MinIO S3-compatible object storage for uploaded post images.                                                | 1        |

### Configuration & Persistence

* **ConfigMaps**: Store non-sensitive environment variables as well as the NGINX routing configuration for the frontend.
* **Secrets**: Store sensitive credentials (passwords, keys, admin credentials) as well as the TLS certificate.
* **PersistentVolumeClaims**: Automatically provisioned by the `volumeClaimTemplates` of the three StatefulSets to prevent data loss across pod restarts.

---

## 2. Traffic Flow Through the Infrastructure

All incoming traffic is handled through a single domain. Instead of routing different subdomains or Ingress paths directly to the backend services, the Kubernetes Ingress forwards 100% of external traffic to the `reddit-app` service. This service then performs path-based reverse proxying to the internal services.

### Traffic Diagram

```mermaid
flowchart TD
    Client(["Client / Browser<br/>(HTTPS)"])
    
    subgraph Cluster ["Kubernetes Cluster (Namespace: reddit)"]
        Ingress["Ingress (reddit-ingress)<br/>NGINX Controller + TLS (cert-manager)"]
        
        subgraph FrontendTier ["Frontend & Reverse Proxy Tier"]
            FrontendSvc["Service: reddit-app (Port 80)"]
            FrontendPod["Pod: reddit-app (NGINX + Angular SPA)"]
        end
        
        subgraph BackendTier ["Application & Auth Tier"]
            ApiSvc["Service: reddit-api (Port 8080)"]
            ApiPod["Pod: reddit-api (Spring Boot)"]
            
            KcSvc["Service: keycloak (Port 8080)"]
            KcPod["Pod: keycloak (IAM / OIDC)"]
        end
        
        subgraph DataTier ["Persistence & Storage Tier (StatefulSets)"]
            RedditDbSvc["Service: reddit-db (Port 5432)"]
            RedditDbPod[("StatefulSet: reddit-db<br/>(PostgreSQL)")]
            
            KcDbSvc["Service: keycloak-db (Port 5432)"]
            KcDbPod[("StatefulSet: keycloak-db<br/>(PostgreSQL)")]
            
            SiloSvc["Service: silo (Port 9000)"]
            SiloPod[("StatefulSet: silo<br/>(MinIO S3)")]
        end
    end

    %% External Flow
    Client -->|"HTTPS (Port 443)<br/>reddit-app.<DOMAIN>"| Ingress
    Ingress -->|"HTTP (Port 80)<br/>Path: /"| FrontendSvc
    FrontendSvc --> FrontendPod

    %% NGINX Reverse Proxy Routing
    FrontendPod -->|"Static Assets<br/>(/*)"| FrontendPod
    FrontendPod -->|"REST & WebSockets<br/>(/api/*, /ws/*)"| ApiSvc
    FrontendPod -->|"Auth & OIDC<br/>(/auth/*)"| KcSvc

    %% Service to Pod Routing
    ApiSvc --> ApiPod
    KcSvc --> KcPod

    %% Internal East-West Communication
    ApiPod -->|"JDBC (Port 5432)"| RedditDbSvc --> RedditDbPod
    ApiPod -->|"S3 API (Port 9000)<br/>Image Uploads"| SiloSvc --> SiloPod
    ApiPod -.->|"OIDC / JWKS Token Validation<br/>(Port 8080)"| KcSvc
    
    KcPod -->|"JDBC (Port 5432)"| KcDbSvc --> KcDbPod
```

The application runs in the course Kubernetes cluster in the namespace `ns-catatonics-staging`,
at https://catatonics.kubernetes.devops.cs.ut.ee.

Deployment is automatic: the GitLab job `deploy_k8s` deploys every change merged into `main` ([deployment.md](deployment.md)).
This page describes what runs in the cluster and the **manual deployment** from a developer computer, used as a fallback and for testing.

## What runs in the cluster

| Component            | Kind        | Image                            | Port               | Storage           |
|----------------------|-------------|----------------------------------|--------------------|-------------------|
| `reddit-db`          | StatefulSet | `postgres:18.6`                  | 5432               | Longhorn PVC, 1Gi |
| `reddit-keycloak-db` | StatefulSet | `postgres:18.6`                  | 5432               | Longhorn PVC, 1Gi |
| `silo`               | StatefulSet | `pgsty/silo`                     | 9000               | Longhorn PVC, 2Gi |
| `reddit-keycloak`    | Deployment  | `quay.io/keycloak/keycloak:26.8` | 8080 (9000 health) | -                 |
| `reddit-api`         | Deployment  | our `reddit-api` image           | 8081               | -                 |
| `reddit-app`         | Deployment  | our `reddit-app` image (nginx)   | 80                 | -                 |

Every component has a Service with the same name, type `ClusterIP` (the databases use headless Services).
The Services are reachable only inside the cluster; the only way in from outside is the Ingress `reddit`.

How a request travels:

```text
browser -> https://catatonics.kubernetes.devops.cs.ut.ee -> Ingress "reddit" (central Traefik, TLS)
                                                             ├── /api/v1 (also the WebSocket /api/v1/ws) -> Service reddit-api:8081
                                                             ├── /auth/realms/reddit, /auth/resources    -> Service reddit-keycloak:8080
                                                             └── /                                       -> Service reddit-app:80 (nginx, frontend files)
```

The Keycloak admin console and the `master` realm are not routed, so they are not reachable.

The nginx config in `infra/k8s/reddit-app-nginx-configmap.yaml` also proxies `/api/v1` and the public Keycloak paths.
It is only used when testing with `kubectl port-forward` (see the end of [Manual Deployment](#manual-deployment-fallback--local-testing));
with the Ingress the requests go to the Services directly.

## Storage

The two databases and Silo keep their data on Longhorn volumes (StorageClass `longhorn`, 3 copies on different nodes).
Each StatefulSet has a `volumeClaimTemplates` entry, so Kubernetes creates one PVC per pod:

| PVC                                  | Pod                    | Mounted at            |
|--------------------------------------|------------------------|-----------------------|
| `postgres-data-reddit-db-0`          | `reddit-db-0`          | `/var/lib/postgresql` |
| `postgres-data-reddit-keycloak-db-0` | `reddit-keycloak-db-0` | `/var/lib/postgresql` |
| `silo-data-silo-0`                   | `silo-0`               | `/data`               |

- Deleting a pod or a StatefulSet keeps the PVC. The new pod gets the same volume and the same data.
- Deleting the PVC or the namespace deletes the data.
- Silo is a StatefulSet and not a Deployment: the CI service account may not create PVCs itself,
  but the StatefulSet controller creates them from the template. A volume is `ReadWriteOnce`, so only one pod may use it at a time.
- Postgres sets the passwords only when the database is created the first time. After that, changing the passwords in
  `reddit-secrets` (CI variables or the local file) breaks the login to the database. Change them in Postgres first, or delete the PVC (data is lost).
- Keycloak imports the realm only into an empty database, so later changes to `realm-reddit-prod.json` are not applied automatically.

```bash
kubectl get pvc
```

## Ingress and TLS

The Ingress is defined in `infra/k8s/ingress.yaml`:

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

## Files

| File                                    | What it is                                                                                                 |
|-----------------------------------------|------------------------------------------------------------------------------------------------------------|
| `infra/k8s/*.yaml`                      | manifests. They contain the placeholders `__API_TAG__`, `__APP_TAG__`, `__APP_ORIGIN__` and `__APP_HOST__` |
| `infra/scripts/generate-k8s-secrets.sh` | creates `infra/k8s/reddit-secrets.local.yaml` with random passwords. An existing file is kept              |
| `infra/scripts/deploy-k8s-man.sh`       | applies the local secret file, builds ConfigMaps, fills placeholders, and applies manifests manually       |

Do not run `kubectl apply -f infra/k8s/` directly: the placeholders would stay in the manifests.

Where the configuration comes from:

| Object                            | Contains                                             | Source                                                                                       |
|-----------------------------------|------------------------------------------------------|----------------------------------------------------------------------------------------------|
| Secret `reddit-secrets`           | database passwords, Keycloak admin, Silo credentials | `generate-k8s-secrets.sh` (the file is ignored by git) or GitLab CI/CD secrets               |
| Secret `gitlab-registry`          | deploy token for pulling our images                  | created once by hand (see above)                                                             |
| ConfigMap `reddit-db-init`        | `init-roles.sh` (database roles and schema)          | `infra/postgres/init-roles.sh`                                                               |
| ConfigMap `reddit-keycloak-realm` | realm `reddit`                                       | `infra/keycloak/realm-reddit-prod.json`, with `https://${APP_HOST}` replaced by `APP_ORIGIN` |
| ConfigMap `reddit-app-nginx`      | nginx config for Kubernetes                          | `infra/k8s/reddit-app-nginx-configmap.yaml`                                                  |
| Secret `reddit-tls`               | TLS certificate and key                              | created and renewed by cert-manager                                                          |
| plain settings (`DB_HOST`, URLs)  | not secret values                                    | `env` in the Deployment manifests                                                            |

## Configuration Management

Kubernetes configuration is managed using ConfigMaps for non-sensitive settings and Secrets for sensitive credentials. This separates environment-specific configuration from application code and container images.

### ConfigMaps

The main application ConfigMap is `reddit-config`, defined in `infra/k8s/reddit-configmap.yaml` in the `ns-catatonics-staging` namespace.

It contains the following configuration values:

| Key                                                     | Purpose                                                          |
|---------------------------------------------------------|------------------------------------------------------------------|
| `postgres-user`                                         | PostgreSQL username (`postgres`).                                |
| `postgres-db`                                           | PostgreSQL database name (`postgres`).                           |
| `java-tool-options`                                     | JVM memory configuration (`-Xmx384m`).                           |
| `db-host`                                               | PostgreSQL service hostname (`reddit-db`).                       |
| `db-port`                                               | PostgreSQL service port (`5432`).                                |
| `storage-endpoint`                                      | Internal Silo object storage endpoint (`http://silo:9000`).      |
| `storage-bucket`                                        | Object storage bucket (`post-images`).                           |
| `keycloak-issuer-uri`                                   | Public Keycloak issuer URL used for authentication.              |
| `spring-security-oauth2-resourceserver-jwt-jwk-set-uri` | Internal Keycloak endpoint for retrieving JWT verification keys. |
| `cors-allowed-origins`                                  | Allowed frontend origin for cross-origin requests.               |

Kubernetes Deployments reference these values using `configMapKeyRef`.

Additional ConfigMaps are used for specific components:

- `reddit-db-init` contains the PostgreSQL initialization script.
- `reddit-keycloak-realm` contains the production Keycloak realm configuration.
- `reddit-app-nginx` contains the frontend's Kubernetes-specific Nginx configuration.

The deployment script generates the database initialization and Keycloak realm ConfigMaps from their source files, keeping the deployed configuration synchronized with the repository.

### Secrets

Sensitive credentials are stored in the Kubernetes Secret `reddit-secrets`, located in the `ns-catatonics-staging` namespace.

The Secret contains:

| Key                        | Purpose                                |
|----------------------------|----------------------------------------|
| `keycloak-admin-user`      | Keycloak administrator username.       |
| `keycloak-admin-password`  | Keycloak administrator password.       |
| `keycloak-db-password`     | Keycloak database password.            |
| `minio-root-user`          | Object storage administrator username. |
| `minio-root-password`      | Object storage administrator password. |
| `postgres-password`        | PostgreSQL administrator password.     |
| `reddit-app-password`      | Application database user password.    |
| `reddit-migrator-password` | Database migration user password.      |

During automated deployment, `infra/scripts/deploy-k8s.sh` creates or updates `reddit-secrets` using credentials supplied through GitLab CI/CD environment variables. The generated Secret is applied to Kubernetes using `kubectl`.

Applications access the required credentials through Kubernetes Secret references, such as `secretKeyRef`, instead of hardcoding passwords in application source code.

For manual deployment, credentials can be generated using `infra/scripts/generate-k8s-secrets.sh` and stored in the Git-ignored `reddit-secrets.local.yaml` file.

Other Kubernetes Secrets include `gitlab-registry`, which provides credentials for pulling private container images, and `reddit-tls`, which contains the TLS certificate and private key managed by cert-manager.

## Manual Deployment (Fallback & Local Testing)

All commands run from the repository root. Use `deploy-k8s-man.sh` when deploying manually from your developer machine.

1. Create the local secrets (only the first time, an existing file is kept):

   ```bash
   bash infra/scripts/generate-k8s-secrets.sh
   ```

2. Choose the image tags. Open the Container Registry of the GitLab project, then `reddit-api` and `reddit-app`.
   The tag is the 8-character commit SHA, for example `f4af1488`. Do not take the "Digest" value next to it.
   CI builds an image only for `main` commits that changed that component, so the two tags can differ.

3. Check everything without creating anything:

   ```bash
   API_TAG=<api tag> APP_TAG=<app tag> APPLY_ARGS=--dry-run=server bash infra/scripts/deploy-k8s-man.sh
   ```

4. Deploy manually:

   ```bash
   API_TAG=<api tag> APP_TAG=<app tag> bash infra/scripts/deploy-k8s-man.sh
   ```

5. Watch the pods until all are `Running` and `1/1` (Ctrl+C to stop):

   ```bash
   kubectl get pods -w
   ```

   The databases, Silo and the frontend are ready in about 20 seconds. Keycloak and `reddit-api` need 1-3 minutes.
   Failed startup or readiness probes of Keycloak in the first minutes and one or two restarts of `reddit-api` are normal.

6. Check the Ingress and the certificate. `ADDRESS` has to be set and the Certificate `READY` has to be `True`
   (after the first deploy this takes 1-2 minutes):

   ```bash
   kubectl get ingress,certificate
   ```

7. Open https://catatonics.kubernetes.devops.cs.ut.ee.

`APP_ORIGIN` is the address the browser uses, by default `https://catatonics.kubernetes.devops.cs.ut.ee`.
The Ingress host, `KC_HOSTNAME`, the token issuer the API expects, CORS and the redirect URIs in the realm are all built from it.

**When `APP_ORIGIN` changes, recreate the Keycloak database** (`kubectl delete statefulset reddit-keycloak-db`,
`kubectl delete pvc postgres-data-reddit-keycloak-db-0`, then deploy again; all Keycloak users are lost):
Keycloak imports the realm only into an empty database, so otherwise it keeps the old redirect URIs.

To test without the Ingress, deploy with `APP_ORIGIN=http://localhost:8080`, then run
`kubectl port-forward svc/reddit-app 8080:80` and open http://localhost:8080. The local port has to match `APP_ORIGIN`.

## Resources and quota

The namespace has the quota `managed-quota`: `limits.cpu` 2, `limits.memory` 6Gi, `requests.storage` 20Gi (our PVCs use 4Gi).

- Every container must have `requests` and `limits` for CPU and memory, otherwise its pods are not created (`FailedCreate`).
- The CPU limits add up to 1500m. 500m stay free on purpose: when a Deployment is updated, the new pod starts before the old one stops,
  and both have to fit into the quota for a moment.

Current usage:

```bash
kubectl describe resourcequota managed-quota
```

## Troubleshooting

| Problem                                      | Check                                         | Usual cause                                                                                                            |
|----------------------------------------------|-----------------------------------------------|------------------------------------------------------------------------------------------------------------------------|
| `ImagePullBackOff`, `not found`              | `kubectl describe pod <name>`                 | wrong tag (Digest instead of tag, or no image for that commit)                                                         |
| `ImagePullBackOff`, `401 Unauthorized`       | `kubectl get secret gitlab-registry`          | wrong or missing deploy token secret                                                                                   |
| pods not created, `exceeded quota`           | `kubectl get events --sort-by=.lastTimestamp` | the limits do not fit into the quota, see above                                                                        |
| pod and PVC stay `Pending`                   | `kubectl describe pvc <name>`                 | wrong `storageClassName`, or `requests.storage` of the quota is used up                                                |
| `password authentication failed` in the logs | `kubectl logs deploy/reddit-api`              | the passwords in `reddit-secrets` changed after the database was created, see [Storage](#storage)                      |
| `CreateContainerConfigError`                 | `kubectl describe pod <name>`                 | the secret `reddit-secrets` or a ConfigMap is missing                                                                  |
| Keycloak stays `0/1` for more than 5 minutes | `kubectl logs deploy/reddit-keycloak`         | database connection or realm import problem                                                                            |
| `reddit-api` keeps restarting                | `kubectl logs deploy/reddit-api --previous`   | database, Keycloak or Silo not reachable                                                                               |
| Ingress has no `ADDRESS`                     | `kubectl get ingress`                         | wrong `ingressClassName`                                                                                               |
| Certificate stays `READY False`              | `kubectl describe certificate reddit-tls`     | wrong issuer name in the annotation, or different hosts in `tls` and `rules`                                           |
| login says "Invalid redirect uri"            | -                                             | `APP_ORIGIN` changed but the Keycloak database was not recreated, or the port-forward port does not match `APP_ORIGIN` |

## Start over

Removes everything the deploy created. The secret `gitlab-registry` stays,
and so does the secret `reddit-tls`: the certificate is reused instead of requested again (Let's Encrypt limits repeated certificates for the same host).

```bash
kubectl delete ingress reddit
kubectl delete deployment reddit-api reddit-app reddit-keycloak
kubectl delete statefulset reddit-db reddit-keycloak-db silo
kubectl delete service reddit-api reddit-app reddit-keycloak reddit-keycloak-db reddit-db silo
kubectl delete configmap reddit-db-init reddit-keycloak-realm reddit-app-nginx
```

The PVCs stay, so the next deploy finds the old data. To delete the data too (cannot be undone):

```bash
kubectl delete pvc postgres-data-reddit-db-0 postgres-data-reddit-keycloak-db-0 silo-data-silo-0
```

Then start again from step 4.
