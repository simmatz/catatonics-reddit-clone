# Deployment

Production runs in the course Kubernetes cluster, namespace `ns-catatonics-staging`: https://catatonics.kubernetes.devops.cs.ut.ee.
It is deployed by the GitLab pipeline when changes are merged into `main`, not by hand.
Pipeline structure: [pipeline.md](pipeline.md). Cluster details and troubleshooting: [kubernetes.md](kubernetes.md).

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
The metrics are scraped inside the cluster by the course VictoriaMetrics (annotations in `reddit/templates/reddit-api-deployment.yaml` of the chart).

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

The Kubernetes configuration is a Helm chart in the separate repository [catdevops26-helm](https://gitlab.cs.ut.ee/devops/teams/catatonics/catdevops26-helm).
This repository builds the images, that one deploys them. On `main`, when `backend/reddit-api` or `frontend/reddit-app` changed:

1. The root pipeline waits for `secrets-scan` and for the child pipelines of the changed components (their tests and the image build).
2. `resolve-tags` finds the newest image tag of `reddit-api` and `reddit-app` in the registry with `infra/scripts/resolve-tag.sh`
   (an image is built only for commits that changed that component, so the two tags can differ).
3. `deploy:staging` starts the pipeline of `catdevops26-helm` on its `main` branch and passes the tags as `API_TAG` and `APP_TAG`.
   It waits for that pipeline (`strategy: depend`), so a failed deploy makes this pipeline fail too.
4. In `catdevops26-helm` the job `deploy:staging` logs in to the cluster with the kubeconfig from `KUBECONFIG_B64`
   (ServiceAccount `cicd-serviceaccount`, rights in `infra/k8s-bootstrap/cicd-rbac.yaml`), creates the Secret `reddit-secrets`
   from its CI variables and runs `helm upgrade --install reddit` with `values-staging.yaml`.
5. `--wait` waits until all Deployments and StatefulSets are ready. If they are not ready within 10 minutes, the job fails.
   Kubernetes keeps the old Pod running until the new one is ready, so a broken version does not replace a working one.

A change of the chart itself is deployed by the pipeline of `catdevops26-helm` alone, with the image tags that run in the cluster.

The data of the databases and Silo is on Longhorn volumes and is not touched by a deploy (see [kubernetes.md](kubernetes.md#storage)).

## GitLab CI/CD variables

The variables are in the `catdevops26-helm` project, this project needs none for the deploy.
Settings -> CI/CD -> Variables. All variables are Protected (available only on the protected `main` branch) and have the environment scope `staging`.

| Variable                                                                                                                                         | Value                                       | Masked |
|--------------------------------------------------------------------------------------------------------------------------------------------------|---------------------------------------------|--------|
| `KUBECONFIG_B64`                                                                                                                                 | kubeconfig of `cicd-serviceaccount`, base64 | yes    |
| `KEYCLOAK_ADMIN`, `MINIO_ROOT_USER`                                                                                                              | names                                       | no     |
| `POSTGRES_PASSWORD`, `REDDIT_MIGRATOR_PASSWORD`, `REDDIT_APP_PASSWORD`, `KEYCLOAK_DB_PASSWORD`, `KEYCLOAK_ADMIN_PASSWORD`, `MINIO_ROOT_PASSWORD` | random passwords (`openssl rand -hex 24`)   | yes    |

Do not change the database passwords after the first deploy: Postgres sets them only when the database is created,
and the database stays on its volume. A changed value breaks the login of `reddit-api` and Keycloak to their databases.

## Troubleshooting

| Problem                                                 | What to do                                                                                                                             |
|---------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------|
| `deploy:staging` fails with `context deadline exceeded` | `kubectl get pods` and `kubectl get events --sort-by=.lastTimestamp`, then the table in [kubernetes.md](kubernetes.md#troubleshooting) |
| `deploy:staging` fails with `Forbidden`                 | the Role in `infra/k8s-bootstrap/cicd-rbac.yaml` does not allow that resource                                                          |
| A cancelled or failed deploy was not repeated           | Retry `deploy:staging` in `catdevops26-helm`, or run a new pipeline on its `main` (keeps the image tags that run now)                  |
| Keycloak realm change is not applied                    | The realm is imported only into an empty database, see [kubernetes.md](kubernetes.md#storage)                                          |
