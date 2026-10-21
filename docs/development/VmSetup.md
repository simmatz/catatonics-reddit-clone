## Virtual Machine Configuration

**Operating system and main dependencies**

The VM runs Linux and uses Docker and Docker Compose to manage the application. The setup script (`bootstrap-vm.sh`) installs Docker, curl, rsync, and Grafana Alloy for monitoring. The VM has 5 GB of RAM and an additional 1 GB of swap memory.

**How the application runs**

The application runs in Docker Compose containers. The main services are the Spring Boot backend (`reddit-api`), Angular frontend (`reddit-app`), two PostgreSQL databases, Keycloak for authentication, Silo for object storage, and Traefik as a reverse proxy.

The deployment script (`deploy-app.sh`) builds and starts the selected services using Docker Compose. Docker health checks are used to check whether services are ready.
