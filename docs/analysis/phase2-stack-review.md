# Phase 2 – Stack Review After VM Deployment

## Revisiting Phase 1 Predictions

In Phase 1, we predicted three difficulties related to container networking, Traefik configuration, and environment variables.

| Predicted difficulty               | Status    | Evidence from VM deployment                                                                                                                                      |
| ---------------------------------- | --------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Container network configuration    | Refuted   | Services communicate through the Docker Compose `reddit` network. The team did not recall any issues with communication between containers during VM deployment. |
| Traefik proxy configuration        | Confirmed | Configuring TLS certificates, verifying HTTPS connections, and ensuring that only intended services were publicly accessible required additional work.           |
| Environment variable configuration | Confirmed | The team encountered problems with Docker containers receiving the expected environment variables, which required debugging during deployment.                   |


## Unexpected Problems in Phase 2

**1. SSH configuration between GitLab and the VM**

Setting up SSH authentication between GitLab CI/CD and the VM required additional configuration. We did not predict this because our initial analysis focused on application containers rather than remote deployment and CI/CD access.

**2. Browser HTTP headers and authentication accessibility**

The team encountered problems with HTTP headers in the browser and making Keycloak registration and login publicly accessible. We did not predict these issues because we focused on reverse proxy configuration rather than browser behavior and authentication endpoints.


## Container Readiness

The application already runs in Docker Compose containers on the VM. The following table evaluates its readiness for migration to Kubernetes in Phase 3.

| Prompt                                         | Current state on the VM                                                                                                                                                                                                                                       | What has to change to run in Kubernetes                                                                                                                 | Effort  |
|------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------|---------|
| Where does state live?                         | PostgreSQL uses the `reddit_db` and `postgres_data` Docker volumes. Silo stores objects in `silo_data`. Traefik stores TLS certificates in `traefik_letsencrypt`.                                                                                             | Use PersistentVolumeClaims for stateful services and ensure data persists across pod restarts.                                                          | M       |
| What is hardcoded?                             | The backend port is 8081 (`application.yml`), the metrics port is 9464, and the JVM heap limit is 384m (`docker-compose.prod.yml`). The upload limit is 5MB. Traefik's ACME email is hardcoded in `infra/traefik/traefik.yml`.                                | Move environment-specific values to configuration where appropriate. Define container resource limits and requests.                                     | S       |
| How is configuration received?                 | deploy-app.sh loads `.env` through Docker Compose. Spring Boot reads variables such as `DB_HOST`, `DB_PORT`, `STORAGE_ENDPOINT`, `STORAGE_BUCKET`, and `KEYCLOAK_ISSUER_URI`.                                                                                 | Replace Compose environment configuration with Kubernetes ConfigMaps and Secrets.                                                                       | M       |
| How many processes run and what starts them?   | Docker Compose manages seven services: Traefik, reddit-api, reddit-app, two PostgreSQL instances, Keycloak, and Silo. infra/scripts/deploy-app.sh builds and starts the selected service.                                                                     | Define Kubernetes Deployments or StatefulSets and Services. Configure appropriate startup and readiness probes.                                         | M       |
| What is written to disk at runtime?            | PostgreSQL stores database files, Silo stores uploaded objects, and Traefik writes certificates to `/letsencrypt/acme.json`. Docker also maintains images and build cache, which the deployment script periodically cleans.                                    | Use persistent storage for application data and certificates. Manage temporary storage separately.                                                      | M       |
| Where do logs go and in which format?          | No application log file or JSON logging configuration is defined in the reviewed files. Container output is available through Docker logs. Traefik uses INFO-level logging, and Hibernate SQL output is enabled. Alloy currently exports metrics, not logs.   | Configure centralized log collection and preferably structured logging.                                                                                 | M       |
| What is the cold start time?                   | The actual startup duration has not been measured. The backend has a 60-second healthcheck start period, Keycloak has 120 seconds, and `deploy-app.sh` waits up to 180 seconds for readiness.                                                                 | Measure startup duration and configure suitable startup and readiness probes.                                                                           | S       |
| What breaks if two backend copies run at once? | The current Compose configuration uses a fixed `container_name: reddit-api` and binds the metrics port to 127.0.0.1:9464. Both instances would also share the same PostgreSQL database and Silo storage. Concurrent startup migrations have not been tested.  | Remove instance-specific deployment constraints, expose metrics per instance, and verify safe concurrent database migrations and shared storage access. | M       |

The main migration tasks are replacing Docker Compose orchestration, managing persistent storage, transferring configuration to Kubernetes, and verifying that the backend can safely run multiple instances.
