# catDevOps26 (team catatonics)

We're building a minimal Reddit-like platform as a set of independently deployable services in a single repository.

## Features

- subreddits
- posts
- media uploads
- comments and up-/downvotes
- notifications

## Tech stack and Structure

| Concern          | Choice                                                                                                                                     |
|------------------|--------------------------------------------------------------------------------------------------------------------------------------------|
| Backend          | Java + Spring Boot                                                                                                                         |
| Frontend         | Angular (TypeScript)                                                                                                                       |
| Database         | PostgreSQL                                                                                                                                 |
| Messaging        | RabbitMQ                                                                                                                                   |
| Identity/Auth    | Keycloak (OIDC)                                                                                                                            |
| Object storage   | Silo                                                                                                                                       |
| Reverse proxy    | Traefik                                                                                                                                    |
| Containerization | Docker + docker-compose                                                                                                                    |
| Build tooling    | Gradle (wrapper committed) for `reddit-api`/`notification-service-api` <br> npm + Angular CLI for `reddit-app`                             | 
| Code quality     | Checkstyle + Google ruleset (4-space) for Java <br> ESLint (`@angular-eslint`) + Prettier for Angular/TS <br> `.editorconfig` at repo root |
| Testing          | JUnit + Mockito (backend) <br> Vitest                                                                                                      |
| Observability    | Spring Boot Actuator + Micrometer → Prometheus → Grafana <br> Loki for logs <br> OpenTelemetry for tracing                                 |

For sturcture we decided on using a **Monorepo** with **separated frontend and backend**.
We´ll also go with two separate network zones (**public and internal**) and wont use a custom auth/gateway service.

The application itself consists out of three independently deployable services:

- reddit-api (backend): synchronous REST-Api
- notification-api (backend): asynchronous notification service
- reddit-app (frontend): Angular SPA

Supporting infrastructure is provided through Docker Compose.

For more detailed infos about techstack and structure see [here](docs/project/techstackAndStructure.md)

## Test Coverage

[![coverage report](https://gitlab.cs.ut.ee/devops/teams/catatonics/catdevops26/badges/main/coverage.svg)](https://gitlab.cs.ut.ee/devops/teams/catatonics/catdevops26/-/commits/main)

## Architecture

```mermaid
flowchart TD
    User(["User<br/><small>Browser client</small>"]):::person

    subgraph Public["Public network (internet-facing)"]
        direction LR
        SPA["Angular SPA<br/><small>TypeScript, Angular</small>"]:::container
        KC["Keycloak<br/><small>Identity provider, OIDC</small>"]:::container
        TR["Traefik<br/><small>Reverse proxy, TLS</small>"]:::container
    end

    subgraph Internal["Internal network (not publicly reachable)"]
        direction TB
        API["Reddit API<br/><small>Spring Boot, validates JWT</small>"]:::container
        NOTIF["Notification Service<br/><small>Spring Boot, validates JWT</small>"]:::container
        DB[("Postgres<br/><small>Data store</small>")]:::db
        MQ{{"RabbitMQ<br/><small>Message broker</small>"}}:::db
        SILO[("Silo<br/><small>S3-compatible, media files</small>")]:::db
    end

    User --> SPA
    SPA -->|OIDC login| KC
    SPA -->|HTTPS + JWT| TR
    SPA -.->|"WebSocket (STOMP)"| TR
    TR --> API
    TR -->|"GET /notifications, poll"| NOTIF
    API --> DB
    API --> MQ
    MQ --> NOTIF
    NOTIF -->|"own schema"| DB
    API -->|S3 API| SILO

    classDef person fill:#08427b,stroke:#052e56,color:#fff
    classDef container fill:#438dd5,stroke:#2e6295,color:#fff
    classDef db fill:#2e6295,stroke:#1c3f5c,color:#fff
```

## Repository layout

```
catdevops26/
├── backend/
│   ├── reddit-api/                  # Spring Boot, own Gradle build - posts, subreddits, votes, validates JWT
│   └── notification-service-api/    # Spring Boot, own Gradle build - consumes RabbitMQ, validates JWT
├── docs/
|   ├── ai/                          # documentation about ai usage
|   ├── analysis/                    # analysis tasks
|   ├── api/                         # Infos about used apis, how they work and how theyre used
|   ├── architecture/                # Detailed overview over the applications Architecture
|   ├── cicd/                        # Manual of the CI/CD pipeline, job overview, architecture, ...
|   ├── development/                 # General development topics like guidelines, testing, setup
|   └── project/                     # organisational documentation about scope, requirements, progess, problems and solutions
├── frontend/
│   └── reddit-app/                  # Angular SPA (Angular CLI project)
├── infra/
│   ├── docker-compose.yml           # local infra: postgres, rabbitmq, keycloak (dev mode), silo
│   ├── docker-compose.prod.yml      # production additions: traefik (TLS), prod keycloak, reddit-api, reddit-app
│   ├── keycloak/                    # realm/client import config (dev and prod)
│   ├── scripts/                     # VM setup and app deploy scripts
│   └── traefik/                     # traefik config (Let's Encrypt)
├── .editorconfig                    # one root config for the whole monorepo, per-filetype sections
├── .env.example                     # template for secrets - copy to .env and fill in
├── .gitlab-ci.yml                   # root pipeline: triggers a child pipeline per changed folder (see docs/cicd)
└── README.md
```

Each top-level folder under `backend/` and `frontend/` is an independent unit with its own CI pipeline in this one repository.
`reddit-api` and `reddit-app` also have a Dockerfile and are deployed automatically (see [deployment](docs/cicd/deployment.md)).

## Running locally

To run the Setup locally follow the full guide in [localSetup](docs/development/localSetup.md)

### Quickstart

If you got all prerequisites already installed and also built it once use the quickstart guide below:<br>
In every Terminal load env variables:<br>
Linux/macOS:

```bash
export $(xargs < .env)
```

Windows (PowerShell):

```powershell
Get-Content .env | ForEach-Object { if ($_ -match '^([^=]+)=(.*)$') { [System.Environment]::SetEnvironmentVariable($matches[1], $matches[2]) } }
```

then start the infra container from the root folder

```bash
docker compose -f infra/docker-compose.yml --env-file .env up -d
```

after that start every service below in a separate terminal to get front- and backend running:

```bash
cd backend/reddit-api 
./gradlew clean build
./gradlew bootRun               # http://localhost:8081
```

```bash
cd backend/notification-service-api
./gradlew clean build
./gradlew bootRun               # http://localhost:8082
```

```bash
cd frontend/reddit-app
npm install
npm start
```

finally open the app by opening http://localhost:4200/ in your browser

