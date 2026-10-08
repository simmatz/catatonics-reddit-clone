# Deployment

Production runs on one VM (ETAIS): https://catvm.cloud.ut.ee.
Everything is deployed by the GitLab pipelines when changes are merged into `main`, not by hand.
Pipeline structure: [pipeline.md](pipeline.md).

## How it works

- Traefik is the only entry point (ports 80 and 443). It gets and renews Let's Encrypt certificates automatically.
- Traefik routes by path:

| Path                                     | Goes to          |
|------------------------------------------|------------------|
| `/`                                      | frontend (nginx) |
| `/api/v1`                                | reddit-api       |
| `/auth/realms/reddit`, `/auth/resources` | Keycloak         |

- Everything else is not reachable from outside: Keycloak admin console and `master` realm, Postgres, RabbitMQ, Silo, Swagger, actuator.
- Deploy jobs connect to the VM over SSH, copy files with rsync and run `docker compose` there. Application images are built on the VM.
- Compose files: `infra/docker-compose.yml` (shared) + `infra/docker-compose.prod.yml` (production). Applications use the `apps` profile,
  so the infra deploy does not touch them.

## GitLab CI/CD variables

Settings → CI/CD → Variables. All variables are Protected (available only on the protected `main` branch).

| Variable                                                                                                                                                                                                          | Value                                         | Masked |
|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------|--------|
| `SSH_PRIVATE_KEY` (type File)                                                                                                                                                                                     | private deploy key, must end with a newline   | no     |
| `SSH_KNOWN_HOSTS`                                                                                                                                                                                                 | VM host key (`ssh-keyscan -t ed25519 <host>`) | no     |
| `DEPLOY_USER`, `APP_HOST`                                                                                                                                                                                         | `debian`, `catvm.cloud.ut.ee`                 | no     |
| `POSTGRES_USER`, `POSTGRES_DB`, `KEYCLOAK_ADMIN`, `MINIO_ROOT_USER`, `STORAGE_BUCKET`                                                                                                                             | names                                         | no     |
| `POSTGRES_PASSWORD`, `REDDIT_MIGRATOR_PASSWORD`, `REDDIT_APP_PASSWORD`, `NOTIFICATIONS_MIGRATOR_PASSWORD`, `NOTIFICATIONS_APP_PASSWORD`, `KEYCLOAK_DB_PASSWORD`, `KEYCLOAK_ADMIN_PASSWORD`, `MINIO_ROOT_PASSWORD` | random passwords (`openssl rand -hex 24`)     | yes    |

Rules:

- Every `${NAME}` used in the compose files must exist as a variable. Otherwise the deploy fails with `Missing CI variable: NAME`.
- A variable reaches a container only if it is also listed in the `environment:` of that service in `docker-compose.prod.yml`.
- Do not change database names and passwords after the first start: Postgres and Keycloak apply them only when their data is created.

## One-time setup

1. Create the VM in ETAIS. Security groups: `default`, `ssh`, and inbound 80 and 443. Nothing else.
2. Create a deploy key and add its public part to `~/.ssh/authorized_keys` of the VM user:

```bash
ssh-keygen -t ed25519 -C "gitlab-ci-deploy" -f ~/.ssh/catvm_deploy -N ""
```

3. Create the GitLab variables above. Make sure `main` is a protected branch.
4. Merge into `main`. The infra pipeline installs Docker, creates a swap file and starts everything.

## Check after a deploy

```bash
curl -s "https://catvm.cloud.ut.ee/api/v1/posts?limit=2"
curl -s https://catvm.cloud.ut.ee/auth/realms/reddit/.well-known/openid-configuration
ssh <vm> docker ps --format '{{.Names}}: {{.Status}}'
```

Then open the site, register, log in and create a post.

## Troubleshooting

| Problem                                           | What to do                                                                                                                                                    |
|---------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `Missing CI variable: NAME`                       | Create the variable in GitLab.                                                                                                                                |
| Deploy job is red or a container keeps restarting | Read the logs on the VM: `docker logs <container> --tail 50`.                                                                                                 |
| `Connection timed out` in a deploy job            | The `ssh` security group does not allow the runner.                                                                                                           |
| A cancelled or failed deploy was not repeated     | Run a new pipeline on `main` (Build → Pipelines → Run pipeline). All child pipelines run.                                                                     |
| Keycloak realm change is not applied              | The realm is imported only once. Remove the containers `reddit-keycloak`, `reddit_keycloak_db` and the volume `catdevops26_postgres_data`, then deploy again. |
| Wrong Postgres password or database name          | Applied only on first start. Fix requires removing the volume `catdevops26_reddit_db` (this deletes the data).                                                |
| Certificate problems                              | Check `docker logs traefik`. Let's Encrypt has rate limits; a staging CA can be enabled in `infra/traefik/traefik.yml`.                                       |
