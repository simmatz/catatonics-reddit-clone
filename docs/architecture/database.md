# Database

## Choice: PostgreSQL

`reddit-api` stores its data in PostgreSQL (16 in the cluster, 18 in local docker-compose). Reasons:

- The data is relational: posts belong to subreddits, votes belong to posts. Foreign keys and unique constraints keep it consistent.
  For example "one vote per user and post" is a unique constraint, so it also holds when two requests arrive at the same time.
- The vote count of a post is a sum over its votes (`SUM(value)`). That is a simple SQL aggregation.
- Transactions: changing a vote and reading the new total happen together.
- It works well with Spring Data JPA and Liquibase, and it is free and open source.

Not stored in the database:

- **Images** are stored in Silo (S3 compatible). The database has only their metadata.
- **Users and passwords** are stored by Keycloak in its own database `keycloak`. Our tables refer to a user only by the Keycloak user id (`UUID`), without a foreign key.

## Where it runs

In Kubernetes the databases `reddit` and `keycloak` are in one PostgreSQL cluster `cluster-postgresql`, run by the CloudNativePG operator:
a primary and a synchronous standby on another node. The applications connect to the Service `cluster-postgresql-rw`.
When the primary is lost, the operator promotes the standby. PostgreSQL 16 is used because the operator of the course cluster (1.22)
does not support newer versions. Details and test results: [high-availability.md](high-availability.md#database).

The roles and grants below are created once when the cluster is created (`templates/postgres-cluster.yaml` of the Helm chart),
locally by `infra/postgres/init-roles.sh`. The operator sets the passwords of the roles from Kubernetes Secrets that the deploy job creates.

## Structure

Everything is in the schema `reddit`.

```mermaid
erDiagram
    subreddits ||--o{ posts : contains
    posts ||--o{ votes : has
    posts ||--o| post_images : has

    subreddits {
        bigint id PK
        varchar name UK
    }
    posts {
        bigint id PK
        bigint subreddit_id FK
        uuid author_id
        varchar author_name
        boolean anonymous
        boolean is_private
        varchar title
        text body
    }
    votes {
        bigint id PK
        bigint post_id FK
        uuid user_id
        smallint value
    }
    post_images {
        bigint id PK
        bigint post_id FK
        varchar storage_key
    }
```

Every table also has `created_at` and `updated_at` (`TIMESTAMPTZ`, filled automatically).

### subreddits

| Column | Type        | Notes                                       |
|--------|-------------|---------------------------------------------|
| id     | BIGSERIAL   | primary key                                 |
| name   | VARCHAR(50) | unique. The row `all` exists from the start |

### posts

| Column       | Type         | Notes                                                                        |
|--------------|--------------|------------------------------------------------------------------------------|
| id           | BIGSERIAL    | primary key                                                                  |
| subreddit_id | BIGINT       | foreign key to `subreddits`, indexed                                         |
| author_id    | UUID         | Keycloak user id (`sub`), also for anonymous posts                           |
| author_name  | VARCHAR(255) | `preferred_username` at creation time (Keycloak allows up to 255 characters) |
| anonymous    | BOOLEAN      | required, default `false`. If `true` the API hides the author                |
| is_private   | BOOLEAN      | required, default `false`. If `true` only the author can see the post        |
| title        | VARCHAR(300) | required (the API accepts at most 100 characters)                            |
| body         | TEXT         | optional                                                                     |

### votes

| Column  | Type      | Notes                                |
|---------|-----------|--------------------------------------|
| id      | BIGSERIAL | primary key                          |
| post_id | BIGINT    | foreign key to `posts`               |
| user_id | UUID      | Keycloak user id (`sub`), indexed    |
| value   | SMALLINT  | only `1` (upvote) or `-1` (downvote) |

Unique constraint on (`post_id`, `user_id`): a user has at most one vote per post.
The vote count of a post is the sum of `value`.

### post_images

| Column            | Type         | Notes                                               |
|-------------------|--------------|-----------------------------------------------------|
| id                | BIGSERIAL    | primary key                                         |
| post_id           | BIGINT       | foreign key to `posts`, unique (one image per post) |
| storage_key       | VARCHAR(255) | key of the object in Silo                           |
| content_type      | VARCHAR(50)  | detected from the file content                      |
| size_bytes        | BIGINT       |                                                     |
| original_filename | VARCHAR(255) | optional                                            |

## Migrations and access

The schema is created by Liquibase migrations (SQL files in `backend/reddit-api/src/main/resources/db/changelog/2026/`) when `reddit-api` starts.
The migration `seed-dummy-posts` (300 test posts) runs only with the Liquibase context `development`, never in production.

Two Postgres roles are used: `reddit_migrator` runs migrations (can change the schema) and `reddit_app` is used by the running service (only reads and writes data).
Details: [devInfos](../development/dev-infos.md).
