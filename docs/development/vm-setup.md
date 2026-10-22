## Virtual Machine Configuration

**Operating system and main dependencies**

The VM runs Debian 13 with 2 vCPUs and 4 GB of RAM. An additional 1 GB of swap memory
was configured to reduce the risk of out-of-memory errors.

Docker and Docker Compose are used to run the application. The setup script (`bootstrap-vm.sh`) installs Docker, curl, rsync and Grafana Alloy for monitoring.

**How the application runs**

The application runs in Docker Compose containers. The main services are:

- `reddit-api` - Spring Boot backend
- `reddit-app` - Angular frontend
- PostgreSQL - application and Keycloak databases
- Keycloak - authentication
- Silo - object storage
- Traefik - reverse proxy and HTTPS

The deployment script (`deploy-app.sh`) builds and starts the selected services using Docker Compose. Docker health checks are used to check whether services are ready.