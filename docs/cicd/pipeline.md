# Pipeline

[Pipeline structure](#pipeline-structure)<br>
[Stages at a glance](#stages-at-a-glance)<br>
[Secrets](#secrets)<br>
[Automatic deployment end to end](#automatic-deployment-end-to-end)<br>
[Manifest Validation](#manifest-validation)<br>
[Kubernetes Deployment Stage](#kubernetes-deployment-stage)<br>
[Reddit-api pipeline](#reddit-api-pipeline)<br>
[Frontend pipeline](#frontend-pipeline)<br>
[Container Image Building and Registry](#container-image-building-and-registry)<br>
[Security scanning](#security-scanning)<br>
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
│   ├── build-image     (main only)
│   └── scan-image      (main only, does not block)
│
├── changed reddit-app? ──────────> frontend child pipeline
│   ├── lint
│   ├── build
│   ├── test
│   ├── build-image     (main only)
│   └── scan-image      (main only, does not block)
│
├── reddit-api-coverage ──────────> backend test coverage (main only)
│
├── resolve-tags ─────────────────> newest image tags (main only, after the child pipelines)
│
└── deploy:staging ───────────────> starts the catdevops26-helm pipeline, which deploys the Helm chart
                                     (main only, when reddit-api or reddit-app changed)
```

There is a single root pipeline with a child pipeline per component.
The root pipeline runs on merge requests and on pushes to `main`. A child pipeline starts only when something inside its component changed.
`resolve-tags` and `deploy:staging` are the last stage of the root pipeline. They wait for the child pipelines, so they run only if their checks and image builds succeeded, and only on `main`.

The configurations are in the `.gitlab-ci.yml` files:

| Component           | Configuration                                                                                   |
|---------------------|-------------------------------------------------------------------------------------------------|
| root                | /.gitlab-ci.yml                                                                                 |
| reddit-api          | /backend/reddit-api/.gitlab-ci.yml                                                              |
| reddit app          | /frontend/reddit-app/.gitlab-ci.yml                                                             |
| shared image build  | /.gitlab/ci/build-image.yml (included by the above)                                             |
| shared image scan   | /.gitlab/ci/scan-image.yml (included by the above)                                              |
| deploy (Helm chart) | [catdevops26-helm](https://gitlab.cs.ut.ee/devops/teams/catatonics/catdevops26-helm) repository |
| secrets scan rules  | /.gitleaks.toml                                                                                 |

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
| scan-image          | reddit-api, frontend | scans the pushed image with Trivy and creates an SBOM (does not block the deploy)      | `main`                    |
| reddit-api-coverage | root                 | runs the backend tests once more to report the coverage number                         | `main`                    |
| resolve-tags        | root                 | finds the newest image tags in the registry                                            | `main`                    |
| deploy:staging      | root                 | starts the `catdevops26-helm` pipeline with the tags and waits for the deploy          | `main`                    |

## Secrets

**Where they are stored.** Only in GitLab, in the CI/CD variables of the `catdevops26-helm` project (the list is in [deployment.md](deployment.md#gitlab-cicd-variables)).
The pipelines of this repository do not need them.
The repository contains no real secrets, only local development values in `.env.example`.

**How they are protected.**

- All variables are *Protected*: they exist only in pipelines on the protected `main` branch. Pipelines of other branches and merge requests cannot read them
  (the merge request jobs do not need them).
- Passwords are *Masked*: if one is ever printed, GitLab replaces it with `[MASKED]` in the job log.
- No job prints a value. The kubeconfig is written straight into a file with `chmod 600`.
- The cluster is reached with the token of the ServiceAccount `cicd-serviceaccount`. Its Role allows only the resources the deploy needs in our namespace.

**How they reach the application.** `scripts/deploy.sh` of `catdevops26-helm` creates the Kubernetes Secrets `reddit-secrets`, `reddit-db-migrator`, `reddit-db-app` and `keycloak-db` from the CI variables
(`kubectl create secret --dry-run=client -o yaml | kubectl apply -f -`, so the values are not written to a file).
The Pods read the values from these Secrets as environment variables. What each Secret contains: [kubernetes.md](kubernetes.md#secrets).

**How accidental leaks are caught.** The `secrets-scan` job runs [gitleaks](https://github.com/gitleaks/gitleaks) with the default rules and `--redact`,
so found values are not printed to the log either.

- In a merge request it scans only the commits of that merge request.
  On `main` it scans the history reachable from the current commit. Secrets in other branches do not affect it.
- A failed scan stops every deploy: `trigger:reddit-api`, `trigger:reddit-app` and `resolve-tags` need `secrets-scan`.
- `.gitleaks.toml` contains one narrow exception: the JDBC URL of the Keycloak database (from local development configuration), whose name contains the word "key".

## Automatic deployment end to end

1. A developer opens a merge request. The pipeline runs `secrets-scan` and the checks of the changed components (code style, build, tests, lint). Nothing is deployed.
2. The merge request is merged into `main`. The push starts the root pipeline.
3. `secrets-scan` checks the history. If it fails, nothing is deployed.
4. The root pipeline starts a child pipeline for every changed application. Each runs its checks first and builds and pushes its image only after all of them passed.
5. `resolve-tags` starts after the child pipelines succeeded and finds the newest image tags. `deploy:staging` passes them to the `catdevops26-helm` pipeline,
   which creates the Secret from its CI variables, runs `helm upgrade --install` and waits up to 10 minutes until everything is ready.
   If a new Pod does not become ready, the job fails and the old Pod keeps running. Details: [deployment.md](deployment.md#how-it-works).
6. The `staging` environment is shown in GitLab under Operate -> Environments.

Automatic rollback is enabled using Helm's `--rollback-on-failure` option. If an upgrade fails, Helm restores the previous successful release and the deployment job remains failed. See [Safe Deployments](safe-deployments.md) for implementation details and test evidence.

To deploy again with the currently running images, run a new pipeline on `main` of `catdevops26-helm` without overriding the image tags.

A manually started pipeline of this repository also works, but there all `changes:` rules count as matched, so every child pipeline runs and new images are built.

## Manifest Validation

Before deployment, the `validate:manifests` job in `catdevops26-helm` validates the Helm chart for both staging and production.

The validation includes:

- `helm lint` to check the Helm chart.
- `helm template` to render Kubernetes manifests using environment-specific values.
- `kubeconform` to validate the rendered Kubernetes manifests against resource schemas.
- `pluto` to detect deprecated Kubernetes API versions.

Manifest validation must succeed before deployment can proceed. Runtime failures, such as unavailable container images or failed readiness checks, are handled by Helm's automatic rollback mechanism.

## Kubernetes Deployment Stage

The deploy is split between this repository and [catdevops26-helm](https://gitlab.cs.ut.ee/devops/teams/catatonics/catdevops26-helm):

1. **Image tags** (`resolve-tags`, this repository): `infra/scripts/resolve-tag.sh` finds the newest tags of `reddit-api` and `reddit-app` in the registry
   and writes them to a dotenv artifact. The tags can differ because the two images are built independently.
2. **Trigger** (`deploy:staging`, this repository): starts the pipeline of `catdevops26-helm` on `main` with `API_TAG` and `APP_TAG` and waits for its result.
3. **Deploy** (`deploy:staging`, `catdevops26-helm`): creates the Secret `reddit-secrets` from the CI variables and runs `helm upgrade --install reddit`
   with `values-staging.yaml`. Helm builds the ConfigMaps from the files in the chart and waits up to 10 minutes until all Deployments and StatefulSets are ready.

The deploy job targets the GitLab `staging` environment of `catdevops26-helm`. How the chart is built is described in its README.

### Reddit API pipeline

This pipeline contains five stages

```text
checkstyle -> assemble -> test -> build-image -> scan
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

This pipeline contains five stages

```text
lint -> build -> test -> build-image -> scan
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

The resulting images are available in the project's GitLab Container Registry. The deploy passes their tags to the Helm chart.


## Security scanning

**Tool.** We use [Trivy](https://github.com/aquasecurity/trivy). One tool scans the operating system packages of the image as well as the
Java and npm dependencies it finds in it, and the same tool creates the SBOM. It is a single container image that needs no server, no account and no Docker daemon,
so it runs on the Kubernetes runners of the course.

**Integration.** The job `scan-image` is defined once in `.gitlab/ci/scan-image.yml` and used by the pipelines of `reddit-api` and `reddit-app`.

- It runs on `main` in the stage `scan`, after `build-image`, and scans exactly the image that was pushed (`$CI_COMMIT_SHORT_SHA`).
- The Trivy image is pinned by version and digest, so the scanner itself cannot change unnoticed.
- The job fails if there is a vulnerability of severity `HIGH` or `CRITICAL` for which a fix exists (`--exit-code 1 --ignore-unfixed`).
  Vulnerabilities without a fix are not reported, because we could not act on them.
- `allow_failure: true`: a failed scan is shown as a warning and does not stop the deploy. A newly published CVE in a base image would otherwise
  block every deploy, including an urgent fix. The trade-off is that somebody has to look at the warning.

**SBOM.** In the same job Trivy writes a software bill of materials in CycloneDX format. It is stored as the job artifact `sbom.cdx.json` of every
`scan-image` job in GitLab, also when the scan fails (`artifacts: when: always`). No `expire_in` is set, so the default of the GitLab instance applies.

We would use it when a new vulnerability is published: find the commit that is deployed (the image tag), open the SBOM of that commit
and check whether the affected package and version are in it.

**How we handle findings.**

1. Package of the base image: rebuild with the updated base image (`eclipse-temurin:25-jre`, `nginx:1.30-alpine`).
2. Own dependency: raise the version in `build.gradle` or `package.json`. For a transitive dependency, override its version.
3. Not exploitable in our application, or the fix is not possible yet: write down the reason in the table above and check it again with the next scan.
