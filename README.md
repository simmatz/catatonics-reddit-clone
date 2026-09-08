# catDevOps26 (team catatonics)

We're building a minimal Reddit-like platform (subreddits, posts, comments, votes, notifications, media uploads) as a set of independently
deployable services in a single repository.

## Tech stack

| Concern          | Choice                                                                                                                                     | Notes                                                                                                                                                                                                                                                                         |
|------------------|--------------------------------------------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Backend          | Java + Spring Boot                                                                                                                         | Two services: `reddit-api` (posts, subreddits, votes) and `notification-service-api` (async notifications)                                                                                                                                                                    |
| Frontend         | Angular (TypeScript)                                                                                                                       | SPA, talks to backend services directly over REST + JWT                                                                                                                                                                                                                       |
| Database         | PostgreSQL                                                                                                                                 | Owned by `reddit-api`; Keycloak uses its own schema/DB                                                                                                                                                                                                                        |
| Messaging        | RabbitMQ                                                                                                                                   | Async event bus between `reddit-api` and `notification-service-api`                                                                                                                                                                                                           |
| Identity/Auth    | Keycloak (OIDC)                                                                                                                            | Handles login/registration/token issuance - no custom auth service                                                                                                                                                                                                            |
| Object storage   | Silo                                                                                                                                       | S3-compatible, self-hosted, for images/gifs/videos (5 MB limit). MinIO's own repo went maintenance-only/archived, so we use this actively maintained fork instead                                                                                                             |
| Reverse proxy    | Traefik                                                                                                                                    | Routing + TLS termination only - no auth logic in the proxy. Works with a local self-signed cert now and switches to real Let's Encrypt certs later (if we get a real domain) by adding a `certResolver` + one label - no tooling change needed either way                    |
| Containerization | Docker + docker-compose                                                                                                                    | One Dockerfile per deployable service (backend/frontend Dockerfiles not written yet - only infra runs in containers today)                                                                                                                                                    |
| Build tooling    | Gradle (wrapper committed) for `reddit-api`/`notification-service-api`; npm + Angular CLI for `reddit-app`                                 | Each backend service is its own independent Gradle build (own `gradlew`/`settings.gradle`), not a multi-module build - see "Running locally"                                                                                                                                  |
| Code quality     | Spotless + google-java-format (AOSP, 4-space) for Java, ESLint (`@angular-eslint`) + Prettier for Angular/TS, `.editorconfig` at repo root | See "Code quality" section below                                                                                                                                                                                                                                              |
| Testing          | JUnit + Mockito (backend), Jasmine/Karma or Jest (frontend)                                                                                | Unit tests per service                                                                                                                                                                                                                                                        |
| Observability    | Spring Boot Actuator + Micrometer → Prometheus → Grafana; Loki for logs; OpenTelemetry for tracing                                         | All fully open-source and self-hosted - no license/subscription needed. Not added to `docker-compose.yml` yet - deferred until `reddit-api`/`notification-service-api` exist and actually emit metrics, so there's something real to scrape/dashboard instead of empty graphs |

## Project structure decisions

**Monorepo**, not multi-repo. Independent release cadence per service is achieved through path-based CI triggers (`rules: changes:` in
GitLab CI) rather than separate repositories - a commit touching only `frontend/` builds and deploys only the frontend image; `backend/` is
unaffected, and vice versa. This avoids keeping API contracts in sync across repos while still giving each service its own build/test/deploy
pipeline.

**Frontend and backend are separated**, not a monolith - Angular SPA is one deployable; the backend is further split into two independently
deployable services (`reddit-api`, `notification-service-api`), each with its own lifecycle, container, and CI pipeline.

**Systems modeling done before deciding**, which drove the structure above:

- Two network zones: a **public zone** (Angular SPA, Keycloak, Traefik) and an **internal zone** not reachable from outside (`reddit-api`,
  `notification-service-api`, Postgres, RabbitMQ, Silo). Traefik is the only entry point, and each internal service still independently
  validates JWTs against Keycloak's JWKS (defense in depth - not relying on network isolation alone).
- `reddit-api` (sync REST) and `notification-service-api` (async, consumes RabbitMQ events) have different scaling/deployment needs, hence
  separate deployables instead of one Spring Boot app.
- No custom auth/gateway service - Keycloak is the identity provider; Traefik stays a pure routing/TLS layer.

## Architecture - C4 container diagram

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

Traefik is the only container exposed publicly alongside Keycloak and the SPA - `reddit-api`, `notification-service-api`, Postgres, RabbitMQ and
Silo have no public port. Each backend service still validates the JWT itself against Keycloak's JWKS endpoint, so a network-isolation
misconfiguration alone isn't enough to grant access without a valid token.

**Notification delivery**: `reddit-api` publishes a domain event (`post.liked`, `post.commented`) to RabbitMQ instead of calling
`notification-service-api` directly - this keeps the like/comment request fast and independent of whether `notification-service-api` is up.
`notification-service-api` consumes the event and persists a row per recipient in its own schema on the same Postgres instance (no separate DB
container needed). The frontend polls `GET /notifications` through Traefik (same JWT) to render the notifications panel - simpler to build
and observe than WebSocket/SSE push for an MVP; real-time push is a possible later upgrade, independent of the RabbitMQ decision above.

## Repository layout

```
catdevops26/
├── backend/
│   ├── reddit-api/                  # Spring Boot, own Gradle build - posts, subreddits, votes, validates JWT
│   └── notification-service-api/    # Spring Boot, own Gradle build - consumes RabbitMQ, validates JWT
├── frontend/
│   └── reddit-app/                  # Angular SPA (Angular CLI project)
├── infra/
│   ├── docker-compose.yml           # postgres, rabbitmq, keycloak, traefik, silo (reddit-api/notification-service-api/frontend not containerized yet)
│   └── keycloak/                    # realm/client import config
├── .editorconfig                    # one root config for the whole monorepo, per-filetype sections
├── .env.example                     # template for secrets - copy to .env and fill in
├── .gitlab-ci.yml                   # stages: lint → test → build → deploy, rules:changes per folder (pipeline not written yet)
└── README.md
```

Each top-level folder under `backend/` and `frontend/` is an independent deployable unit meant to get its own Dockerfile and CI pipeline
within this one repository.

## Code quality

**`.editorconfig`** (repo root) sets the baseline for every editor/IDE regardless of file type - indentation, charset, line endings,
trailing whitespace. One file for the whole monorepo (`root = true`), with per-filetype sections (Java, Gradle, TS/HTML/SCSS, YAML,
Markdown).

**Backend (`reddit-api`, `notification-service-api`)** - [Spotless](https://github.com/diffplug/spotless) with
`google-java-format` in **AOSP style**.
Configured independently in each service's `build.gradle`. `check` depends on `spotlessCheck`, so a normal `./gradlew check` (or `build`) fails on unformatted code.

```bash
cd backend/reddit-api
./gradlew spotlessCheck   # fails the build if formatting is off
./gradlew spotlessApply   # auto-fixes it
```

**Frontend (`reddit-app`)** - [ESLint](https://eslint.org/) via `@angular-eslint/schematics and Prettier for formatting.

```bash
cd frontend/reddit-app
npm run lint
```

## Running locally

**1. Infra** (Postgres, RabbitMQ, Keycloak, Traefik, Silo). `.env` lives at the repo root (not in `infra/`) so it can hold future
frontend/backend variables too, not just infra ones. Docker Compose only auto-loads a `.env` from the compose file's own directory, so from
the repo root you need to point it at the root `.env` explicitly:

```bash
cp .env.example .env   # first time only - fill in real values
docker compose -f infra/docker-compose.yml --env-file .env up -d
```

**2. Backend services** - each is an independent Gradle build, run separately:

```bash
cd backend/reddit-api && ./gradlew bootRun               # http://localhost:8081
cd backend/notification-service-api && ./gradlew bootRun # http://localhost:8082
```

Swagger UI / OpenAPI docs (public, no auth needed):

- reddit-api: http://localhost:8081/swagger-ui/index.html
- notification-service-api: http://localhost:8082/swagger-ui/index.html

**3. Frontend**:

```bash
cd frontend/reddit-app
npm install    # first time only
npm start      # http://localhost:4200
```

All three (backend services + frontend) currently run as local processes, not containers - only the infra layer in step 1 is
containerized so far.

## Auth (JWT via Keycloak)

Both `reddit-api` and `notification-service-api` validate JWTs as OAuth2 resource servers (`spring-boot-starter-oauth2-resource-server`),
independently, against the same Keycloak realm - the shared piece isn't a shared code module, it's a single source of truth for the *value*: the `KEYCLOAK_ISSUER_URI`
env var, set once in the root `.env`, that both services' `application.yml` read via
`${KEYCLOAK_ISSUER_URI:http://localhost:8888/realms/reddit}` (the fallback default is why this works even when running as local Gradle
processes that don't load `.env` themselves).

The `reddit` realm is provisioned automatically on Keycloak startup via `infra/keycloak/realm-reddit.json`
(`start-dev --import-realm`) - no manual admin-console clicking required. It includes:

- a public client `reddit-app` (for the future Angular SPA login flow, redirect to `http://localhost:4200`)
- a test user (`testuser` / `testuser`) for local testing of protected endpoints without building the login flow first

Only `/actuator/health` and Swagger are public - everything else needs a Bearer token.

## Get auth token

```bash
TOKEN=$(curl -s -X POST http://localhost:8888/realms/reddit/protocol/openid-connect/token \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "grant_type=password&client_id=reddit-app&username=testuser&password=testuser" | jq -r .access_token)
```

## Make a request with token

```bash
curl -H "Authorization: Bearer $TOKEN" http://localhost:8081/api/v1/whatever
```
