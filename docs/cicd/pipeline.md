# Pipeline

[Pipeline structure](#pipeline-structure)<br>
[Stages at a glance](#stages-at-a-glance)<br>
[Secrets](#secrets)<br>
[Automatic deployment end to end](#automatic-deployment-end-to-end)<br>
[Kubernetes Deployment Stage](#kubernetes-deployment-stage)<br>
[Reddit-api pipeline](#reddit-api-pipeline)<br>
[Frontend pipeline](#frontend-pipeline)<br>
[Container Image Building and Registry](#container-image-building-and-registry)<br>
[Infra pipeline](#infra-pipeline)<br>
See also: [Deployment](deployment.md)

## Pipeline structure

```text
Root pipeline (merge requests and pushes to main)
│
├── secrets-scan ─────────────────> gitleaks, must pass before anything is deployed
│
├── changed infra? ───────────────> infra child pipeline
│   ├── validate        (merge requests)
│   ├── bootstrap       (main only)
│   └── deploy          (main only)
│
├── changed reddit-api? ──────────> reddit-api child pipeline (waits for infra)
│   ├── checkstyle
│   ├── assemble
│   ├── test
│   ├── build-image     (main only)
│   └── deploy          (main only)
│
├── changed reddit-app? ──────────> frontend child pipeline (waits for infra)
│   ├── lint
│   ├── build
│   ├── test
│   ├── build-image     (main only)
│   └── deploy          (main only)
│
└── reddit-api-coverage ──────────> backend test coverage (main only)
```

There is a single root pipeline with a child pipeline per component.
The root pipeline runs on merge requests and on pushes to `main`. A child pipeline starts only when something inside its component changed.
`deploy` is the last stage of every child pipeline, so it runs only if all earlier stages succeeded, and only on `main`.

The configurations are in the `.gitlab-ci.yml` files:

| Component             | Configuration                                      |
|-----------------------|----------------------------------------------------|
| root                  | /.gitlab-ci.yml                                    |
| reddit-api            | /backend/reddit-api/.gitlab-ci.yml                 |
| reddit app            | /frontend/reddit-app/.gitlab-ci.yml                |
| infra                 | /infra/.gitlab-ci.yml                              |
| shared SSH/deploy job | /.gitlab/ci/ssh-deploy.yml (included by the above) |
| secrets scan rules    | /.gitleaks.toml                                    |

## Stages at a glance

| Stage               | Pipeline             | What it does                                                                           | Runs on                   |
|---------------------|----------------------|----------------------------------------------------------------------------------------|---------------------------|
| secrets-scan        | root                 | looks for passwords, keys and tokens in the commits (gitleaks)                         | merge requests and `main` |
| checkstyle          | reddit-api           | checks the code style, no warnings allowed                                             | reddit-api changed        |
| assemble (build)    | reddit-api           | compiles the backend and builds the jar                                                | reddit-api changed        |
| test                | reddit-api           | runs unit tests and measures coverage                                                  | reddit-api changed        |
| lint                | frontend             | checks the code with ESLint                                                            | reddit-app changed        |
| build               | frontend             | builds the Angular app                                                                 | reddit-app changed        |
| test                | frontend             | runs the frontend tests                                                                | reddit-app changed        |
| build-image         | reddit-api, frontend | builds the container image with Buildah and pushes it to the GitLab Container Registry | `main`                    |
| validate            | infra                | checks that the production compose files are valid                                     | merge requests            |
| bootstrap           | infra                | prepares the VM: Docker, rsync, swap file, Grafana Alloy                               | `main`                    |
| deploy              | infra                | copies files, writes the `.env` from CI variables, starts the infra containers         | `main`                    |
| deploy              | reddit-api, frontend | copies the sources, builds the image on the VM, starts it, waits until it is healthy   | `main`                    |
| reddit-api-coverage | root                 | runs the backend tests once more to report the coverage number                         | `main`                    |

## Secrets

**Where they are stored.** Only in GitLab: Settings -> CI/CD -> Variables (the list is in [deployment.md](deployment.md#gitlab-cicd-variables)).
The repository contains no real secrets, only `${NAME}` placeholders in the compose files and local development values in `.env.example`.

**How they are protected.**

- All variables are *Protected*: they exist only in pipelines on the protected `main` branch. Pipelines of other branches and merge requests cannot read them
  (the merge request jobs do not need them: `validate` uses a fake `APP_HOST`).
- Passwords are *Masked*: if one is ever printed, GitLab replaces it with `[MASKED]` in the job log.
- The SSH deploy key is a *File* variable: GitLab writes it to a temporary file inside the job and the scripts only use the path.
- No job prints a value. The `.env` file is written with `printf` straight into a file, and a missing variable is reported by name only.
- The VM is reached over SSH with a dedicated deploy key. The host key is pinned in `SSH_KNOWN_HOSTS`, password login is not used.

**How they reach the application.** The infra deploy takes every `${NAME}` it finds in the compose files, reads the value from the job environment
and writes it to `.env`. The file is copied over SSH to the VM (`catdevops26/.env`) and gets `chmod 600`, so only its owner can read it.
Docker Compose then passes the values to the containers that list them in their `environment:`.

**How accidental leaks are caught.** The `secrets-scan` job runs [gitleaks](https://github.com/gitleaks/gitleaks) with the default rules and `--redact`,
so found values are not printed to the log either.

- In a merge request it scans only the commits of that merge request.
  On `main` it scans the history reachable from the current commit. Secrets in other branches do not affect it.
- A failed scan stops every deploy: `trigger:infra`, `trigger:reddit-api` and `trigger:reddit-app` need `secrets-scan`.
- `.gitleaks.toml` contains one narrow exception: the JDBC URL of the Keycloak database (from local development configuration), whose name contains the word "key".

## Automatic deployment end to end

1. A developer opens a merge request. The pipeline runs `secrets-scan` and the checks of the changed components (code style, build, tests, lint, compose validation). Nothing is deployed.
2. The merge request is merged into `main`. The push starts the root pipeline.
3. `secrets-scan` checks the history. If it fails, nothing is deployed.
4. The root pipeline starts a child pipeline for every changed component. `trigger:reddit-api` and `trigger:reddit-app` wait for the infra pipeline if infra changed too.
5. Every child pipeline runs its checks first. Its `deploy` stage starts only after all of them passed.
6. Infra deploy: `bootstrap` prepares the VM (Docker, swap, Alloy), then `deploy` copies `infra/`, writes the `.env` from the CI variables, runs `docker compose up -d` and recreates Traefik.
7. Application deploy: the job copies `infra/` and the sources to the VM and runs `infra/scripts/deploy-app.sh`.
   It builds the image from the Dockerfile on the VM, starts the container and waits up to 180 seconds for its health check.
   If the container does not become healthy, the job fails. Old images are removed afterwards.
8. `resource_group: production` lets only one deploy run at a time. The `production` environment with its URL is shown in GitLab under Operate -> Environments.

There is no automatic rollback. To redeploy everything (for example after a cancelled deploy), run a new pipeline on `main` manually: Build -> Pipelines -> Run pipeline.
For manually started pipelines all `changes:` rules count as matched, so every child pipeline runs.

## Kubernetes Deployment Stage

The Kubernetes deployment is automated through the `deploy_k8s` job defined in the root `.gitlab-ci.yml` file. The job runs on the default branch when changes are made to the backend, frontend, or infrastructure files.

The deployment process consists of the following steps:

1. **Pipeline dependencies:** The deployment job waits for the relevant backend, frontend, and infrastructure child pipelines to complete successfully.

2. **Container image resolution:** The `infra/scripts/resolve-tag.sh` script determines the appropriate GitLab Container Registry image tags for `reddit-api` and `reddit-app`. The tags can differ because the two images are built independently.

3. **Kubernetes authentication:** The job decodes the `KUBECONFIG_B64` GitLab CI/CD variable into a kubeconfig file and uses it to authenticate with the Kubernetes cluster.

4. **Secret management:** The `infra/scripts/deploy-k8s.sh` script creates or updates the `reddit-secrets` Kubernetes Secret using credentials supplied through GitLab CI/CD environment variables. These include PostgreSQL, Keycloak, Silo object storage, and application database credentials.

5. **ConfigMap generation:** The deployment script generates and applies the `reddit-db-init` ConfigMap from the PostgreSQL initialization script and the `reddit-keycloak-realm` ConfigMap from the production Keycloak realm configuration.

6. **Manifest preparation:** The script processes the Kubernetes manifests in `infra/k8s`, replacing placeholders with the resolved container image tags, application origin, and hostname. Local-only YAML files are excluded.

7. **Kubernetes deployment:** The prepared manifests are applied using `kubectl apply`, creating or updating resources in the `ns-catatonics-staging` namespace.

8. **Rollout verification:** The pipeline checks the rollout status of the `reddit-api`, `reddit-app`, and `reddit-keycloak` Deployments, as well as the `silo` StatefulSet. Each check has a five-minute timeout.

The deployment job targets the GitLab `staging` environment. If a deployment command fails or a rollout does not complete successfully within the timeout, the job fails.

### Reddit API pipeline

This pipeline contains four stages

```text
checkstyle -> assemble -> test -> deploy
```

**Checkstyle**: checks main and test source code with

```Bash
./gradlew --no-daemon --console=plain checkstyleMain checkstyleTest
```

**Assemble**: builds the reddit API to verify that the backend can be compiled and assembled

```Bash
./gradlew --no-daemon --console=plain clean assemble
```

**Test**: runs backend test suite

```Bash
./gradlew --no-daemon --console=plain test
```

**Deploy** (`main` only): copies `infra/` and the service sources to the VM and runs `infra/scripts/deploy-app.sh reddit-api` there.
The script builds the image from the Dockerfile, starts the container and waits until it is healthy; the job fails if it does not become healthy.

### Frontend pipeline

This pipeline contains four stages

```text
lint -> build -> test -> deploy
```

Before each job it installs the dependencies inside the frontend directory with:

```Bash
npm ci --prefer-offline
```

The npm cache gets stored between jobs to speed up the process.

**Lint**: checks frontend code using ESLint Setup

```Bash
npm run lint
```

**Build**: verifies successful build of the Angular frontend

```Bash
npm run build
```

**Test**: runs frontend test suite

```Bash
npm test
```

**Deploy** (`main` only): copies `infra/` and the frontend sources to the VM and runs `infra/scripts/deploy-app.sh reddit-app` there.
The image is built from the Dockerfile (Angular build, served by nginx).

### Container Image Building and Registry

The project uses GitLab CI/CD to build container images for the backend (`reddit-api`) and frontend (`reddit-app`). The image-building configuration is shared between both components and is defined in `.gitlab/ci/build-image.yml`.

**Building container images**

The images are built using Buildah (`quay.io/buildah/stable:v1.43.5`) in the GitLab CI/CD pipeline.

The backend uses `backend/reddit-api` as its build context, while the frontend uses `frontend/reddit-app`.

The `build-image` job runs only on the default branch, after the preceding validation, build, and test stages have succeeded.

Why Buildah: the GitLab runners run as pods in Kubernetes, so there is no Docker daemon, and Docker-in-Docker would need privileged containers.
Buildah builds images from the same Dockerfiles without a daemon and without root (`STORAGE_DRIVER=vfs`, `BUILDAH_ISOLATION=chroot`).
The course recommends Buildah or BuildKit. The base images in the Dockerfiles use full names (`docker.io/library/...`),
because Buildah cannot ask which registry to use for a short name when there is no terminal.

The `reddit-api` job passes `--build-arg COMMIT_HASH=$CI_COMMIT_SHORT_SHA` (variable `BUILD_ARGS`), so the commit is written into
`git.properties` inside the image and matches the image tag.

**Image tagging and versioning**

Each container image receives two tags:

- `$CI_COMMIT_SHORT_SHA` – identifies the Git commit used to build the image.
- `latest` – identifies the most recently published image from the default branch.

For example, the backend image is tagged as:

```text
$CI_REGISTRY_IMAGE/reddit-api:$CI_COMMIT_SHORT_SHA
$CI_REGISTRY_IMAGE/reddit-api:latest
```

The frontend uses the same strategy with the image name `reddit-app`.

**Pushing images to GitLab Container Registry**

The pipeline authenticates to the private GitLab Container Registry using the predefined variables `CI_REGISTRY`, `CI_REGISTRY_USER`, and `CI_REGISTRY_PASSWORD`.

Buildah then builds each image and pushes both tags to the registry:

```shell
buildah push "$CI_REGISTRY_IMAGE/$IMAGE_NAME:$CI_COMMIT_SHORT_SHA"
buildah push "$CI_REGISTRY_IMAGE/$IMAGE_NAME:latest"
```

The resulting images are available in the project's GitLab Container Registry and can be referenced by Kubernetes Deployment manifests.

The existing production deployment on the ETAIS VM is managed separately through SSH-based deployment scripts.

### Infra pipeline

```text
validate -> bootstrap -> deploy
```

**Validate** (merge requests): checks that the production docker compose configuration is valid.

**Bootstrap** (`main` only): prepares the VM with `infra/scripts/bootstrap-vm.sh`: installs Docker and rsync, creates a 1 GB swap file and installs Grafana Alloy as a systemd service. Alloy reads the metrics of `reddit-api` from `localhost:9464` every 60 seconds and pushes them to the course monitoring system. The script writes the Alloy config and reloads the service, so it is safe to run repeatedly.

**Deploy** (`main` only): copies `infra/` to the VM, builds the `.env` file from GitLab CI/CD variables and starts all infrastructure containers
with `docker compose up -d`. Traefik is always recreated, because it reads its config file only at startup.
