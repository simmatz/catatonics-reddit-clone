# Persistent Storage Architecture & Setup

This documentation outlines the persistent storage solutions used in the project, detailing the architectural separation between structured relational data and unstructured binary object storage, as well as how persistence is managed.

## 1. Storage Solutions Overview

To handle different data types efficiently, the architecture separates persistence into two distinct storage engines:

1. **PostgreSQL (Relational Database):** Used for structured application data, transactional integrity, and identity/access management records.
2. **MinIO (S3-Compatible Object Storage):** Used for unstructured binary data, specifically user-uploaded images attached to posts.

All stateful workloads in Kubernetes are deployed using **StatefulSets** paired with **PersistentVolumeClaims (PVCs)** provisioned dynamically via `volumeClaimTemplates`. This guarantees stable network identities and persistent block storage across pod restarts, rescheduling, and updates.

### Storage Components Matrix

| StatefulSet / Service | Storage Engine | Purpose / Stored Data | Volume Mount Path | Access Mode |
| :--- | :--- | :--- | :--- | :--- |
| `reddit-db` | PostgreSQL | Core application domain data (posts, votes, image metadata). | `/var/lib/postgresql/data` | `ReadWriteOnce` |
| `keycloak-db` | PostgreSQL | Identity and Access Management data (Keycloak realms, users, clients, sessions). | `/var/lib/postgresql/data` | `ReadWriteOnce` | 
| `silo` | MinIO | S3-compatible object storage for uploaded post images. | `/data` | `ReadWriteOnce` |

## 2. Storage Architecture Diagram

```mermaid
flowchart TD
    subgraph ApplicationTier ["Application Tier (Stateless Deployments)"]
        ApiPod["reddit-api<br/>(Spring Boot)"]
        KcPod["keycloak<br/>(IAM / OIDC)"]
    end

    subgraph StorageTier ["Persistence Tier (Kubernetes StatefulSets)"]
        subgraph DbGroup ["Relational Storage (PostgreSQL)"]
            RedditDbSvc["Service: reddit-db:5432"]
            RedditDbPod["StatefulSet: reddit-db"]
            RedditPvc[("PVC: reddit-db-data<br/>/var/lib/postgresql/data")]

            KcDbSvc["Service: keycloak-db:5432"]
            KcDbPod["StatefulSet: keycloak-db"]
            KcPvc[("PVC: keycloak-db-data<br/>/var/lib/postgresql/data")]
        end

        subgraph ObjectGroup ["Object Storage (MinIO S3)"]
            SiloSvc["Service: silo:9000"]
            SiloPod["StatefulSet: silo"]
            SiloPvc[("PVC: silo-data<br/>/data (Bucket: reddit-images)")]
        end
    end

    %% Connections
    ApiPod -->|"JDBC / SQL"| RedditDbSvc --> RedditDbPod
    RedditDbPod --- RedditPvc

    KcPod -->|"JDBC / SQL"| KcDbSvc --> KcDbPod
    KcDbPod --- KcPvc

    ApiPod -->|"S3 API (HTTP)"| SiloSvc --> SiloPod
    SiloPod --- SiloPvc
```

## 3. Detailed Setup & Architecture

### A. Relational Storage: PostgreSQL (`reddit-db` & `keycloak-db`)

Rather than sharing a single database instance, the system enforces strict data isolation by provisioning two separate PostgreSQL StatefulSets (`infra/k8s/reddit-db-statefulset.yaml` and `infra/k8s/keycloak-db-statefulset.yaml`).

* **Database Isolation:**
    * `reddit-db` exclusively serves the `reddit-api` backend.
    * `keycloak-db` exclusively serves the `keycloak` authentication server.
    * This prevents schema collisions, isolates resource contention, and allows independent backup and scaling policies.

* **Schema Management & Migrations:**
    * Database schemas for `reddit-db` are managed declaratively via **Liquibase**. When `reddit-api` starts up, it automatically checks and applies pending SQL migrations.

* **Kubernetes Persistence Configuration:**
    * Each StatefulSet defines a `volumeClaimTemplate` requesting a `ReadWriteOnce` PersistentVolume using the cluster's default `StorageClass`.
    * The volume is mounted into the container at `/var/lib/postgresql/data`.
    * Credentials (usernames, passwords, database names) are injected securely at runtime from `reddit-secrets` and `keycloak-secrets`.

### B. Object Storage: MinIO (`silo`)

Binary media files are decoupled from the relational database to keep database backups lightweight and queries fast. Instead of storing BLOBs in PostgreSQL, images are stored in **MinIO**, an S3-compatible object storage server.

* **Storage Workflow:**
    1. When a user uploads an image via `PostImageController`, `reddit-api` validates the file type and magic bytes (`ImageSniffer` and `PostImageValidator`).
    2. `MinioFileStorageService` connects to the internal `silo` service on port `9000` using the MinIO Java SDK (`StorageConfig.java`).
    3. The binary file is uploaded to the dedicated `reddit-images` bucket under a unique object key.
    4. Only the object metadata (object key, content type, file size, and association to the post ID) is persisted in the `post_images` table inside `reddit-db`.
    5. When clients request an image, `reddit-api` streams the object from `silo` back to the client, keeping the MinIO instance completely private inside the cluster.

* **Kubernetes Persistence Configuration:**
    * The `silo` StatefulSet provisions a `ReadWriteOnce` PVC mounted at `/data`.
    * MinIO runs in standalone server mode.
    * Access and secret keys are managed via `silo-secrets` and shared with `reddit-api` via environment variables.
