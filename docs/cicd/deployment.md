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
