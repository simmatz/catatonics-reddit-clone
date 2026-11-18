# Pipeline

[Pipeline structure](#pipeline-structure)<br>
[Stages at a glance](#stages-at-a-glance)<br>
[Secrets](#secrets)<br>
[Automatic deployment end to end](#automatic-deployment-end-to-end)<br>
[Kubernetes Deployment Stage](#kubernetes-deployment-stage)<br>
[Reddit-api pipeline](#reddit-api-pipeline)<br>
[Frontend pipeline](#frontend-pipeline)<br>
[Container Image Building and Registry](#container-image-building-and-registry)<br>
See also: [Deployment](deployment.md)

## Pipeline structure

```text
Root pipeline (merge requests and pushes to main)
│
├── secrets-scan ─────────────────> gitleaks, must pass before anything is deployed
│
├── changed reddit-api? ──────────> reddit-api child pipeline
│   ├── checkstyle
│   ├── assemble
│   ├── test
│   └── build-image     (main only)
│
├── changed reddit-app? ──────────> frontend child pipeline
│   ├── lint
│   ├── build
│   ├── test
│   └── build-image     (main only)
│
├── reddit-api-coverage ──────────> backend test coverage (main only)
│
└── deploy_k8s ───────────────────> deploy to Kubernetes (main only, after the child pipelines,
                                     when reddit-api, reddit-app or infra changed)
```

There is a single root pipeline with a child pipeline per component.
The root pipeline runs on merge requests and on pushes to `main`. A child pipeline starts only when something inside its component changed.
`deploy_k8s` is the last stage of the root pipeline. It waits for the child pipelines, so it runs only if their checks and image builds succeeded, and only on `main`.

The configurations are in the `.gitlab-ci.yml` files:

| Component             | Configuration                                      |
|-----------------------|----------------------------------------------------|
| root                  | /.gitlab-ci.yml                                    |
| reddit-api            | /backend/reddit-api/.gitlab-ci.yml                 |
| reddit app            | /frontend/reddit-app/.gitlab-ci.yml                |
| shared image build    | /.gitlab/ci/build-image.yml (included by the above) |
| deploy script         | /infra/scripts/deploy-k8s.sh                       |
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
| reddit-api-coverage | root                 | runs the backend tests once more to report the coverage number                         | `main`                    |
| deploy_k8s          | root                 | applies the Kubernetes manifests with the newest image tags, waits for the rollout     | `main`                    |

## Secrets

**Where they are stored.** Only in GitLab: Settings -> CI/CD -> Variables (the list is in [deployment.md](deployment.md#gitlab-cicd-variables)).
The repository contains no real secrets, only local development values in `.env.example`.

**How they are protected.**

- All variables are *Protected*: they exist only in pipelines on the protected `main` branch. Pipelines of other branches and merge requests cannot read them
  (the merge request jobs do not need them).
- Passwords are *Masked*: if one is ever printed, GitLab replaces it with `[MASKED]` in the job log.
- No job prints a value. The kubeconfig is written straight into a file with `chmod 600`.
- The cluster is reached with the token of the ServiceAccount `cicd-serviceaccount`. Its Role allows only the resources the deploy needs in our namespace.

**How they reach the application.** `deploy-k8s.sh` creates the Kubernetes Secret `reddit-secrets` from the CI variables
(`kubectl create secret --dry-run=client -o yaml | kubectl apply -f -`, so the values are not written to a file).
The Pods read the values from that Secret as environment variables.

**How accidental leaks are caught.** The `secrets-scan` job runs [gitleaks](https://github.com/gitleaks/gitleaks) with the default rules and `--redact`,
so found values are not printed to the log either.

- In a merge request it scans only the commits of that merge request.
  On `main` it scans the history reachable from the current commit. Secrets in other branches do not affect it.
- A failed scan stops every deploy: `trigger:reddit-api`, `trigger:reddit-app` and `deploy_k8s` need `secrets-scan`.
- `.gitleaks.toml` contains one narrow exception: the JDBC URL of the Keycloak database (from local development configuration), whose name contains the word "key".

## Automatic deployment end to end

1. A developer opens a merge request. The pipeline runs `secrets-scan` and the checks of the changed components (code style, build, tests, lint). Nothing is deployed.
2. The merge request is merged into `main`. The push starts the root pipeline.
3. `secrets-scan` checks the history. If it fails, nothing is deployed.
4. The root pipeline starts a child pipeline for every changed application. Each runs its checks first and builds and pushes its image only after all of them passed.
5. `deploy_k8s` starts after the child pipelines succeeded. It finds the newest image tags, creates the Secret from the CI variables,
   applies the ConfigMaps and manifests and waits up to 5 minutes for each rollout. If a new Pod does not become ready, the job fails
   and the old Pod keeps running. Details: [deployment.md](deployment.md#how-it-works).
6. The `staging` environment is shown in GitLab under Operate -> Environments.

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
checkstyle -> assemble -> test -> build-image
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

**Build-image** (`main` only): see [Container Image Building and Registry](#container-image-building-and-registry).

### Frontend pipeline

This pipeline contains four stages

```text
lint -> build -> test -> build-image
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

**Build-image** (`main` only): the image is built from the Dockerfile (Angular build, served by nginx),
see [Container Image Building and Registry](#container-image-building-and-registry).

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

The resulting images are available in the project's GitLab Container Registry. `deploy_k8s` puts their tags into the Kubernetes Deployment manifests.
