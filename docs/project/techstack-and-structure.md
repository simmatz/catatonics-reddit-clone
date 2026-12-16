## Tech stack

| Concern          | Choice                                                                                                                                     | Versions                                    | Notes                                                                                                                                                             |
|------------------|--------------------------------------------------------------------------------------------------------------------------------------------|---------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Backend          | Java <br> Spring Boot                                                                                                                      | 25 <br> 4.1.1                               | One service: `reddit-api` (posts, subreddits, votes)                                                                                                              |
| Frontend         | Angular (TypeScript)                                                                                                                       | 22.1.x                                      | SPA, talks to backend services directly over REST + JWT and over WebSocket (STOMP) for live updates                                                               |
| Database         | PostgreSQL                                                                                                                                 | 18                                          | Owned by `reddit-api`; Keycloak uses its own schema/DB                                                                                                            |
| Real-time        | WebSocket + STOMP (Spring simple broker, `@stomp/stompjs`)                                                                                 | -                                           | Live votes and new posts, sent by `reddit-api` over `/api/v1/ws`                                                                                                  |
| Identity/Auth    | Keycloak (OIDC)                                                                                                                            | latest                                      | Handles login/registration/token issuance - no custom auth service                                                                                                |
| Object storage   | Silo                                                                                                                                       | latest                                      | S3-compatible, self-hosted, for images/gifs/videos (5 MB limit). MinIO's own repo went maintenance-only/archived, so we use this actively maintained fork instead |
| Reverse proxy    | Traefik                                                                                                                                    | latest                                      | Routing + TLS termination only - no auth logic in the proxy. Gets and renews Let's Encrypt certificates automatically (HTTP-01) in production; not used locally   |
| Containerization | Docker <br> docker-compose                                                                                                                 | 4.92.0 <br> 5.5.1                           | One Dockerfile per deployable service (`reddit-api`, `reddit-app`). Locally only the infra runs in containers                                                     |
| Build tooling    | Gradle (wrapper committed) for `reddit-api`<br> npm + Angular CLI for `reddit-app`                                                         | <br><br>9.7.1 <br><br><br> 11.19.0 + 22.1.7 | The backend is its own independent Gradle build (own `gradlew`/`settings.gradle`), not a multi-module build - see "Running locally"                               |
| Code quality     | Checkstyle + Google ruleset (4-space) for Java <br> ESLint (`@angular-eslint`) + Prettier for Angular/TS <br> `.editorconfig` at repo root | latest <br><br> 22.2.0 + 3.9.6<br>          | See "Code quality" section below                                                                                                                                  |
| Testing          | JUnit + Mockito (backend) <br> Vitest                                                                                                      | -                                           | Unit tests per service                                                                                                                                            |
| Observability    | OpenTelemetry SDK (metrics, traces) -> VictoriaMetrics, VictoriaTraces -> Grafana <br> Loki for logs                                       | -                                           | All fully open-source and self-hosted - no license/subscription needed. Provided by the course cluster, not part of the local `docker-compose.yml`                |

## Project structure decisions

**Monorepo**, not multi-repo. Independent release cadence per service is achieved through path-based CI triggers (`rules: changes:` in
GitLab CI) rather than separate repositories - a commit touching only `frontend/` builds and deploys only the frontend image; `backend/` is
unaffected, and vice versa. This avoids keeping API contracts in sync across repos while still giving each service its own build/test/deploy
pipeline.

**Frontend and backend are separated**, not a monolith - Angular SPA is one deployable; the backend (`reddit-api`) is a separate deployable with its own
lifecycle, container, and CI pipeline.

**Systems modeling done before deciding**, which drove the structure above:

- Two network zones: a **public zone** (Angular SPA, Keycloak, Traefik) and an **internal zone** not reachable from outside (`reddit-api`,
  Postgres, Silo). Traefik is the only entry point, and `reddit-api` still independently
  validates JWTs against Keycloak's JWKS (defense in depth - not relying on network isolation alone).
- No custom auth/gateway service - Keycloak is the identity provider; Traefik stays a pure routing/TLS layer.
