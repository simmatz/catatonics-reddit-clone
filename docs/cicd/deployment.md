# Deployment

Production runs on one VM (ETAIS): https://catvm.cloud.ut.ee.
Everything is deployed by the GitLab pipelines when changes are merged into `main`, not by hand.
Pipeline structure: [pipeline.md](pipeline.md). 
The Kubernetes deployment [kubernetes.md](kubernetes.md).

## How the application is accessed

| What                       | Value                                                          |
|----------------------------|----------------------------------------------------------------|
| URL                        | https://catvm.cloud.ut.ee                                      |
| IP address                 | 193.40.153.42                                                  |
| Ports open to the internet | 22 (SSH, key login only), 80 (redirects to HTTPS), 443 (HTTPS) |
| Everything else            | closed (ETAIS security group), including the metrics port 9464 |

Traefik is the only container with public ports (80 and 443). It routes requests by path:

| Path                                     | Goes to          |
|------------------------------------------|------------------|
| `/`                                      | frontend (nginx) |
| `/api/v1`, `/api/v1/ws` (websocket)      | reddit-api       |
| `/auth/realms/reddit`, `/auth/resources` | Keycloak         |

These are not reachable from outside: Keycloak admin console and `master` realm, Swagger UI, actuator, Postgres, Silo.
The metrics port 9464 of `reddit-api` is bound to `127.0.0.1` of the VM only. Grafana Alloy reads it there and pushes the metrics out.

### HTTPS and certificates

- All traffic uses HTTPS. A request to port 80 gets `308 Permanent Redirect` to the same address on HTTPS.
- The certificate is issued by Let's Encrypt. Traefik requests and renews it by itself (ACME, HTTP-01 challenge). The challenge uses port 80, so it has to stay open.
- A certificate is valid for 90 days, Traefik renews it about 30 days before it expires. No manual steps are needed.
- The certificate and its private key are stored in `acme.json` in the Docker volume `traefik_letsencrypt`. It survives container restarts and is not in git.
- TLS ends at Traefik. Inside the VM, containers talk to each other over the private Docker network `reddit` without TLS.
- The settings are in `infra/traefik/traefik.yml`. Traefik reads them only at start, so the infra deploy always recreates its container.

Check from your computer:

```bash
curl -sI https://catvm.cloud.ut.ee/ | head -1
```

```bash
echo | openssl s_client -connect catvm.cloud.ut.ee:443 -servername catvm.cloud.ut.ee 2>/dev/null | openssl x509 -noout -issuer -dates
```

## How it works

- Deploy jobs connect to the VM over SSH, copy files with rsync and run `docker compose` there. Application images are built on the VM.
- Compose files: `infra/docker-compose.yml` (shared) + `infra/docker-compose.prod.yml` (production). Applications use the `apps` profile,
  so the infra deploy does not touch them.

## GitLab CI/CD variables

Settings -> CI/CD -> Variables. All variables are Protected (available only on the protected `main` branch).

| Variable                                                                                                                                         | Value                                         | Masked |
|--------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------|--------|
| `SSH_PRIVATE_KEY` (type File)                                                                                                                    | private deploy key, must end with a newline   | no     |
| `SSH_KNOWN_HOSTS`                                                                                                                                | VM host key (`ssh-keyscan -t ed25519 <host>`) | no     |
| `DEPLOY_USER`, `APP_HOST`                                                                                                                        | `debian`, `catvm.cloud.ut.ee`                 | no     |
| `POSTGRES_USER`, `POSTGRES_DB`, `KEYCLOAK_ADMIN`, `MINIO_ROOT_USER`, `STORAGE_BUCKET`                                                            | names                                         | no     |
| `POSTGRES_PASSWORD`, `REDDIT_MIGRATOR_PASSWORD`, `REDDIT_APP_PASSWORD`, `KEYCLOAK_DB_PASSWORD`, `KEYCLOAK_ADMIN_PASSWORD`, `MINIO_ROOT_PASSWORD` | random passwords (`openssl rand -hex 24`)     | yes    |

Rules:

- Every `${NAME}` used in the compose files must exist as a variable. Otherwise the deploy fails with `Missing CI variable: NAME`.
- A variable reaches a container only if it is also listed in the `environment:` of that service in `docker-compose.prod.yml`.
- Do not change database names and passwords after the first start: Postgres and Keycloak apply them only when their data is created.

## Kubernetes Deployment

In addition to the existing VM-based deployment using Docker Compose, the project includes Kubernetes manifests for deploying the application to the course Kubernetes cluster.

The Kubernetes configuration is located in `infra/k8s/` and targets the namespace `ns-catatonics-staging`.

### Kubernetes Manifest Files

The application is divided into multiple Kubernetes resources:

| Component | Kubernetes resources | Purpose |
|---|---|---|
| Frontend | Deployment and Service (`reddit-app`) | Runs the Angular frontend served by nginx |
| Backend | Deployment and Service (`reddit-api`) | Runs the backend REST API |
| Keycloak | Deployment and Service (`reddit-keycloak`) | Provides authentication and identity management |
| Application database | StatefulSet and Service (`reddit-db`) | Runs the PostgreSQL database for the application |
| Keycloak database | StatefulSet and Service (`reddit-keycloak-db`) | Runs PostgreSQL for Keycloak |
| Silo | Deployment and Service (`silo`) | Provides object storage |
| Configuration | ConfigMaps | Supplies the PostgreSQL initialization script and Keycloak realm configuration |
| Credentials | Secrets | Supplies application credentials and private registry authentication |

The database StatefulSets and Silo deployment use `emptyDir` volumes for temporary storage. Data stored in these volumes does not persist when the corresponding Pod is removed or replaced.

The frontend nginx configuration forwards `/api/v1` requests to the backend Service and `/auth` requests to Keycloak.

### Accessing Images from the Private GitLab Registry

The backend and frontend container images are stored in the project's private GitLab Container Registry:

```text
registry.gitlab.cs.ut.ee/devops/teams/catatonics/catdevops26/reddit-api:latest
registry.gitlab.cs.ut.ee/devops/teams/catatonics/catdevops26/reddit-app:latest
```

Because the registry is private, Kubernetes needs authentication credentials to pull these images.

The project uses a Kubernetes Secret named `gitlab-registry` to provide registry authentication. The Secret must exist in the same namespace as the Pods that use it.

The application Deployment manifests reference this Secret through `imagePullSecrets`, allowing Kubernetes to authenticate when downloading container images.

### Registry Authentication and Secret Management

Registry authentication uses a GitLab deploy token with permission to read images from the Container Registry.

The credentials are stored in a Kubernetes Secret of type `kubernetes.io/dockerconfigjson`, named `gitlab-registry`.

The local Secret manifest is stored in `infra/k8s/gitlab-registry.local.yaml`. It contains sensitive authentication data and is excluded from Git using `.gitignore`.

Other application credentials are stored separately in the `reddit-secrets` Kubernetes Secret. Its local manifest, `infra/k8s/reddit-secrets.local.yaml`, is also excluded from version control.

The application Deployments reference the required Secret values through Kubernetes environment variable references (`secretKeyRef`).

Real credentials must never be committed to the repository.

### Deployment Procedure

The intended deployment process is:

1. Configure access to the course Kubernetes cluster and select the correct Kubernetes context.
2. Ensure the namespace `ns-catatonics-staging` exists and the user has the required permissions.
3. Create the registry authentication Secret and application Secrets.
4. Apply the ConfigMaps and Kubernetes manifests from `infra/k8s/`.
5. Verify that Pods start successfully and that the required images can be pulled from the private registry.
6. Check the Services and test application connectivity.

For local testing, the frontend Service can be accessed using:

```shell
kubectl port-forward -n ns-catatonics-staging svc/reddit-app 8080:80
```

The application would then be available at `http://localhost:8080`, provided the Pods are running and the authentication configuration is compatible with this address.

### Current Deployment Status

The Kubernetes manifests have passed local client-side parsing checks, and the frontend nginx configuration has passed a syntax check.

However, deployment to the Kubernetes cluster has not yet been verified because the current user does not have the required Kubernetes RBAC permissions.

The current `localhost:8080` authentication configuration is intended for local port-forward testing. A permanent externally accessible Kubernetes deployment would require an appropriate public hostname, routing configuration, and further integration testing.

## Troubleshooting

| Problem                                           | What to do                                                                                                                                                    |
|---------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `Missing CI variable: NAME`                       | Create the variable in GitLab.                                                                                                                                |
| Deploy job is red or a container keeps restarting | Read the logs on the VM: `docker logs <container> --tail 50`.                                                                                                 |
| `Connection timed out` in a deploy job            | The `ssh` security group does not allow the runner.                                                                                                           |
| A cancelled or failed deploy was not repeated     | Run a new pipeline on `main` (Build -> Pipelines -> Run pipeline). All child pipelines run.                                                                   |
| Keycloak realm change is not applied              | The realm is imported only once. Remove the containers `reddit-keycloak`, `reddit_keycloak_db` and the volume `catdevops26_postgres_data`, then deploy again. |
| Wrong Postgres password or database name          | Applied only on first start. Fix requires removing the volume `catdevops26_reddit_db` (this deletes the data).                                                |
| Certificate problems                              | Check `docker logs traefik`. Let's Encrypt has rate limits; a staging CA can be enabled in `infra/traefik/traefik.yml`.                                       |
