# Local project setup
This Page documents the step you have to complete, when you want to run the team catatonics dev-ops project on your local computer. 

[Prerequisites](#prerequisites) <br>
[First time starting](#first-time-starting) <br>
[Running the Project locally](#running-the-project-locally) <br>

## Prerequisites
Assuming you start on freshly new out-of-the-box machine/VM, install the following before trying to run the project. If you have everything successfully installed yet, you can [skip](#first-time-starting) this chapter.  <br>

[Git](#git) <br>
[Docker](#docker-desktop) <br>
[JDK 25](#jdk-25) <br>
[Node.js](#nodejs) <br>


### Git
Required to clone the repo from Gitlab

| Windows                                                   | MacOS                                                 | Linux                                                   |
|-----------------------------------------------------------|-------------------------------------------------------|---------------------------------------------------------|
| [Installation Guide](https://git-scm.com/install/windows) | [Installation Guide](https://git-scm.com/install/mac) | [Installation Guide](https://git-scm.com/install/linux) |

### Docker Desktop
Required to start the infrastructure container of the project. 

| Windows                                                                              | MacOS                                                                            | Linux                                                                      |
|--------------------------------------------------------------------------------------|----------------------------------------------------------------------------------|----------------------------------------------------------------------------|
| [Installation Guide](https://docs.docker.com/desktop/setup/install/windows-install/) | [Installation Guide](https://docs.docker.com/desktop/setup/install/mac-install/) | [Installation Guide](https://docs.docker.com/desktop/setup/install/linux/) |
On Windows: make sure to use the WSL 2 backend

### JDK 25
The backend runs on Java so a jdk is required.

| Windows                                                                                        | MacOS                                                                                      | Linux                                                                                        |
|------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------|
| [Installation Guide](https://www.oracle.com/europe/java/technologies/downloads/#jdk25-windows) | [Installation Guide](https://www.oracle.com/europe/java/technologies/downloads/#jdk25-mac) | [Installation Guide](https://www.oracle.com/europe/java/technologies/downloads/#jdk25-linux) |
On Windows: make sure to use the WSL 2 backend

### Node.js
To run the apps frontend you need to install Node.js from [here](https://nodejs.org/en/download)


## First time starting:
### 1. Clone the repo into your workspace
Clone the repo with 

```bash
git clone https://gitlab.cs.ut.ee/devops/teams/catatonics/catdevops26.git
```

### 2. Set up .env variables
To get the environment set up for local use or development you need to fill in values into the `.env.example` file.
After that copy it into the `.env with` following command in your terminal:

```bash
cp .env.example .env
```

## Running the project locally
### 1. Export environment variables

The plain JVM process we use (Gradle `bootRun`) doesn't load `.env` on its own, so you have to export it into your shell first. Both Docker
Compose and the backend services read from the same root `.env`. You need to do this in every new shell you open.

Linux/macOS:

```bash
export $(xargs < .env)
```

Windows (PowerShell):

```powershell
Get-Content .env | ForEach-Object { if ($_ -match '^([^=]+)=(.*)$') { [System.Environment]::SetEnvironmentVariable($matches[1], $matches[2]) } }
```

### 2. Start infrastructure containers
To start up the underlying infrastructure of the system to be precise Postgres, RabbitMQ, Keycloak, Traefik and Silo, inside the projects root folder execute:

```bash
docker compose -f infra/docker-compose.yml --env-file .env up -d
```
Since docker Compose only autoloads a `.env` from the compose file's own directory, you need to point at the root `.env` explicitly.
This also creates the per-service database roles and schemas automatically (see [Database roles](/docs/development/devInfos.md) below) -
but only on a **fresh** `reddit_db` volume. If you already have one from before role separation was introduced, wipe it once:

```bash
docker compose -f infra/docker-compose.yml --env-file .env down -v
docker compose -f infra/docker-compose.yml --env-file .env up -d
```

### 3. Start backend services

Each service is an independent Gradle build, so they need to be run in separate terminals. Liquibase applies the existing migrations automatically on startup.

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

Swagger UI / OpenAPI docs (public, no auth needed) to test if services are running:

- reddit-api: http://localhost:8081/swagger-ui/index.html
- notification-service-api: http://localhost:8082/swagger-ui/index.html

### 4. Start the frontend
To get the frontend running execute following, again in a separate terminal:
```bash
cd frontend/reddit-app
npm install
npm start
```
Reach the web frontend via:
- reddit-app: http://localhost:4200

---

