# Pipeline

[Root pipeline](#root-pipeline)<br>
[Reddit-api pipeline](#reddit-api-pipeline)<br>
[Notification-service api pipeline](#notification-service-api-pipeline)<br>
[Frontend pipeline](#frontend-pipeline)<br>
[Infra pipeline](#infra-pipeline)<br>
See also: [Deployment](deployment.md)

The projects current pipeline structure looks like this:

```text
Root pipeline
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
│   └── deploy          (main only)
│
├── changed notification-service? ─> notification child pipeline
│   ├── checkstyle
│   ├── assemble
│   └── test
│
└── changed reddit-app? ──────────> frontend child pipeline (waits for infra)
    ├── lint
    ├── build
    ├── test
    └── deploy          (main only)
```

As you can see there is a single root pipeline with the corresponding child pipelines per application component.
The root pipeline triggers on merge requests and on pushes to `main` whereas the child pipelines trigger when something inside their respective component gets changed.
`deploy` is the last stage, so it only runs if all previous stages succeeded, and only on `main`.

You can find the configurations inside the .gitlab-ci.yml files

| Component                | Configuration                                       |
|--------------------------|-----------------------------------------------------|
| root                     | /.gitlab-ci.yml                                     |
| reddit-api               | /backend/reddit-api/.gitlab-ci.yml                  |
| notification-service-api | /backend/notification-service-api/.gitlab-ci.yml    |
| reddit app               | /frontend/reddit-app/.gitlab-ci.yml                 |
| infra                    | /infra/.gitlab-ci.yml                               |
| shared SSH/deploy job    | /.gitlab/ci/ssh-deploy.yml (included by the above)  |

## Stages

### Root pipeline

The root pipeline mostly contains triggers for either the child pipelines or a trigger called no-relevant-changes which triggers nothing when none of the components is affected by an event.
`trigger:reddit-api` and `trigger:reddit-app` wait for `trigger:infra` (if infra changed), so infrastructure is deployed before the applications.

To redeploy everything (for example after a cancelled deploy), run a new pipeline on `main` manually: Build → Pipelines → Run pipeline.
For manually started pipelines all `changes:` rules count as matched, so every child pipeline runs.

### Reddit API pipeline

This pipeline contains four stages

```text
checkstyle → assemble → test → deploy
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

### Notification service API pipeline

This pipeline contains three stages

```text
checkstyle → assemble → test
```

**Checkstyle**: checks main and test source code with

```Bash
./gradlew --no-daemon --console=plain checkstyleMain checkstyleTest
```

**Assemble**: builds the notification service API to verify that the backend can be compiled and assembled

```Bash
./gradlew --no-daemon --console=plain clean assemble
```

**Test**: runs backend test suite

```Bash
./gradlew --no-daemon --console=plain test
```

### Frontend pipeline

This pipeline contains four stages

```text
lint → build → test → deploy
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

### Infra pipeline

```text
validate → bootstrap → deploy
```

**Validate** (merge requests): checks that the production docker compose configuration is valid.

**Bootstrap** (`main` only): prepares the VM with `infra/scripts/bootstrap-vm.sh` (installs Docker and rsync, creates a 1 GB swap file). Safe to run repeatedly.

**Deploy** (`main` only): copies `infra/` to the VM, builds the `.env` file from GitLab CI/CD variables and starts all infrastructure containers
with `docker compose up -d`. Traefik is always recreated, because it reads its config file only at startup.
