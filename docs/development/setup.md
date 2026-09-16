# Running locally

First time only:

```bash
cp .env.example .env   # fill in real values
```

## 1. Export environment variables

A plain JVM process (Gradle `bootRun`) doesn't load `.env` on its own, so export it into your shell first - both Docker
Compose and the backend services read from the same root `.env`.

Linux/macOS:

```bash
export $(xargs < .env)
```

Windows (PowerShell):

```powershell
Get-Content .env | ForEach-Object { if ($_ -match '^([^=]+)=(.*)$') { [System.Environment]::SetEnvironmentVariable($matches[1], $matches[2]) } }
```

## 2. Start infrastructure containers

Postgres, RabbitMQ, Keycloak, Traefik, Silo. Docker Compose only auto-loads a `.env` from the compose file's own directory,
so from the repo root you need to point it at the root `.env` explicitly:

```bash
docker compose -f infra/docker-compose.yml --env-file .env up -d
```

This also creates the per-service database roles and schemas automatically (see [Database roles](#database-roles) below) -
but only on a **fresh** `reddit_db` volume. If you already have one from before role separation was introduced, wipe it once:

```bash
docker compose -f infra/docker-compose.yml --env-file .env down -v
docker compose -f infra/docker-compose.yml --env-file .env up -d
```

## 3. Start backend services

Each is an independent Gradle build, run separately. Liquibase applies the existing migrations automatically on startup -
no manual step needed for that.

```bash
cd backend/reddit-api && ./gradlew bootRun               # http://localhost:8081
cd backend/notification-service-api && ./gradlew bootRun # http://localhost:8082
```

Swagger UI / OpenAPI docs (public, no auth needed):

- reddit-api: http://localhost:8081/swagger-ui/index.html
- notification-service-api: http://localhost:8082/swagger-ui/index.html

## 4. Start the frontend

```bash
cd frontend/reddit-app
npm install
npm start
```

- reddit-app: http://localhost:4200

---

## Working with migrations

Migrations already in the repo apply themselves - the following is only for when *you* are adding a new one.

To create a new changeset, run `createChangeDir` with a short description of what it does:

```bash
./gradlew createChangeDir -Pid=<short-description>   # e.g. -Pid=add-comments-table
```

It creates an empty, correctly-named SQL file under `src/main/resources/db/changelog/<year>/`, with the Liquibase
formatted-SQL header (author, taken from `git config user.name`) already filled in - just add your `CREATE TABLE`/`ALTER
TABLE`/etc. statements below it.

## Database roles

`reddit_db` uses one Postgres user per service, split into a **migrator** role (DDL - creates/alters schema and tables, used
only by Liquibase) and an **app** role (DML only - `SELECT`/`INSERT`/`UPDATE`/`DELETE`, used by the running application). This
way a bug or a compromised endpoint in `reddit-api` can never touch schema structure, or reach into
`notification-service-api`'s tables (and vice versa) - each app role only has grants on its own service's schema.

Roles/schemas are created once by [`infra/postgres/init-roles.sh`](../../infra/postgres/init-roles.sh), mounted into
`/docker-entrypoint-initdb.d/` - like all Postgres init scripts, it only runs the *first* time the `reddit_db` volume is
initialized (see the note in step 2 above if you already have an older volume).

| Service                  | Schema                 | Migrator role            | App role            |
|--------------------------|------------------------|--------------------------|---------------------|
| reddit-api               | `reddit`               | `reddit_migrator`        | `reddit_app`        |
| notification-service-api | `reddit_notifications` | `notifications_migrator` | `notifications_app` |

Each service's `application-local.yml` points `spring.datasource.*` at the app role and `spring.liquibase.*` at the migrator
role - two separate JDBC connections to the same database, used for two different purposes.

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

### Get auth token

```bash
TOKEN=$(curl -s -X POST http://localhost:8888/realms/reddit/protocol/openid-connect/token \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "grant_type=password&client_id=reddit-app&username=testuser&password=testuser" | jq -r .access_token)
```

### Make a request with token

```bash
curl -H "Authorization: Bearer $TOKEN" http://localhost:8081/api/v1/whatever
```
