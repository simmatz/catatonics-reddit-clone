# Pipeline

[Root pipeline](#root-pipeline)<br>
[Reddit-api pipeline](#reddit-api-pipeline)<br>
[Notification-service api pipeline](#notification-service-api-pipeline)<br>
[Frontend pipeline](#frontend-pipeline)

The projects current pipeline structure looks like this:

```text
Root pipeline
│
├── changed reddit-api? ──────────> reddit-api child pipeline
│   ├── checkstyle
│   ├── assemble
│   └── test
│
├── changed notification-service? ─> notification child pipeline
│   ├── checkstyle
│   ├── assemble
│   └── test
│
└── changed reddit-app? ──────────> frontend child pipeline
    ├── lint
    ├── build
    └── test
```

As you can see there is a single root pipeline with the corresponding child pipelines per application component.
The root pipeline triggers on merge and merge requests whereas the child pipelines trigger when something inside their respective component gets changed.

You can find the configurations inside the .gitlab.ci.yml files

| Component                | Configuration                                  |
|--------------------------|------------------------------------------------|
| root                     | /gitlab.ci.yml                                 |
| reddit-api               | /backend/reddit-api/gitlab.ci.yml              |
| notification-service-api | /backend/notfication-service-api/gitlab.ci.yml |
| reddit app               | /frontend/reddit-app/gitlab.ci.yml             |

## Stages

### Root pipeline

The root pipeline mostly contains triggers for either the child pipelines or a trigger called no-relevant-changes which triggers nothing when none of the components is affected by an event.

### Reddit API pipeline

This pipeline contains three stages

```text
checkstyle → assemble → test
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

This pipeline contains three stages

```text
lint → build → test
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
