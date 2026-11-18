# Deployment

Production runs in the course Kubernetes cluster, namespace `ns-catatonics-staging`: https://catatonics.kubernetes.devops.cs.ut.ee.
It is deployed by the GitLab pipeline when changes are merged into `main`, not by hand.
Pipeline structure: [pipeline.md](pipeline.md). Cluster details, manual deploy and troubleshooting: [kubernetes.md](kubernetes.md).

Until phase 3 the application ran on an ETAIS VM (`catvm.cloud.ut.ee`) with Docker Compose and its own Traefik.
That VM deployment is removed: its pipeline jobs, scripts and compose file are no longer in the repository.

## How the application is accessed

| What                   | Value                                                                    |
|------------------------|--------------------------------------------------------------------------|
| URL                    | https://catatonics.kubernetes.devops.cs.ut.ee                            |
| Entry point            | Ingress `reddit` on the central Traefik of the cluster, ports 80 and 443 |
| Reachable from outside | only the paths below, everything else has no route                       |

| Path                                     | Goes to                        |
|------------------------------------------|--------------------------------|
| `/`                                      | `reddit-app` (nginx, frontend) |
| `/api/v1`, `/api/v1/ws` (WebSocket)      | `reddit-api`                   |
| `/auth/realms/reddit`, `/auth/resources` | Keycloak                       |

Not reachable from outside: Keycloak admin console and `master` realm, `/healthz` and `/readyz` (these paths end in the frontend and return its page),
metrics port 9464, Postgres, Silo.
The metrics are scraped inside the cluster by the course VictoriaMetrics (annotations in `reddit-api-deployment.yaml`).

### HTTPS and certificates

- cert-manager requests the certificate from Let's Encrypt (ClusterIssuer `letsencrypt-prod`, HTTP-01 check) and renews it before it expires.
- The certificate and key are stored in the Secret `reddit-tls`.
- TLS ends at Traefik. Inside the cluster the Services talk plain HTTP.

Check from your computer:

```bash
curl -sI https://catatonics.kubernetes.devops.cs.ut.ee/ | head -1
```

```bash
echo | openssl s_client -connect catatonics.kubernetes.devops.cs.ut.ee:443 -servername catatonics.kubernetes.devops.cs.ut.ee 2>/dev/null | openssl x509 -noout -issuer -dates
```

## How it works

The root pipeline job `deploy_k8s` runs on `main` when `backend/reddit-api`, `frontend/reddit-app` or `infra` changed:

1. It waits for `secrets-scan` and for the child pipelines of the changed components (their tests and the image build).
2. `infra/scripts/resolve-tag.sh` finds the newest image tag of `reddit-api` and `reddit-app` in the registry
   (an image is built only for commits that changed that component, so the two tags can differ).
3. It logs in to the cluster with the kubeconfig from `KUBECONFIG_B64` (ServiceAccount `cicd-serviceaccount`, rights in `infra/k8s-bootstrap/cicd-rbac.yaml`).
4. `infra/scripts/deploy-k8s.sh` creates the Secret `reddit-secrets` from the CI variables, builds the ConfigMaps from the source files,
   fills the placeholders in `infra/k8s/*.yaml` and applies everything.
5. `kubectl rollout status` waits until the new Pods are ready. If they are not ready within 5 minutes, the job fails.
   Kubernetes keeps the old Pod running until the new one is ready, so a broken version does not replace a working one.

The data of the databases and Silo is on Longhorn volumes and is not touched by a deploy (see [kubernetes.md](kubernetes.md#storage)).

## GitLab CI/CD variables

Settings -> CI/CD -> Variables. All variables are Protected (available only on the protected `main` branch).

| Variable                                                                                                                                         | Value                                       | Masked |
|--------------------------------------------------------------------------------------------------------------------------------------------------|---------------------------------------------|--------|
| `KUBECONFIG_B64`                                                                                                                                 | kubeconfig of `cicd-serviceaccount`, base64 | no     |
| `KEYCLOAK_ADMIN`, `MINIO_ROOT_USER`                                                                                                              | names                                       | no     |
| `POSTGRES_PASSWORD`, `REDDIT_MIGRATOR_PASSWORD`, `REDDIT_APP_PASSWORD`, `KEYCLOAK_DB_PASSWORD`, `KEYCLOAK_ADMIN_PASSWORD`, `MINIO_ROOT_PASSWORD` | random passwords (`openssl rand -hex 24`)   | yes    |

Do not change the database passwords after the first deploy: Postgres sets them only when the database is created,
and the database stays on its volume. A changed value breaks the login of `reddit-api` and Keycloak to their databases.

## Troubleshooting

| Problem                                       | What to do                                                                                                                             |
|-----------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------|
| `deploy_k8s` fails in `rollout status`        | `kubectl get pods` and `kubectl get events --sort-by=.lastTimestamp`, then the table in [kubernetes.md](kubernetes.md#troubleshooting) |
| `deploy_k8s` fails with `Forbidden`           | the Role in `infra/k8s-bootstrap/cicd-rbac.yaml` does not allow that resource                                                          |
| A cancelled or failed deploy was not repeated | Run a new pipeline on `main` (Build -> Pipelines -> Run pipeline) or retry the `deploy_k8s` job                                        |
| Keycloak realm change is not applied          | The realm is imported only into an empty database, see [kubernetes.md](kubernetes.md#storage)                                          |
