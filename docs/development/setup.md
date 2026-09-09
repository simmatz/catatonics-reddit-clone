# Running locally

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
