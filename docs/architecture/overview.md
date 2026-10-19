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
    SPA -.->|"WebSocket (STOMP)"| TR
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

Traefik is the only container with public ports (80/443). The SPA, the API (`/api/v1`) and Keycloak (`/auth/realms/reddit`) are reached through it;
Postgres, RabbitMQ and Silo have no public port. Each backend service still validates the JWT itself against Keycloak's JWKS endpoint, so a network-isolation
misconfiguration alone isn't enough to grant access without a valid token.

**Live updates**: the SPA keeps a WebSocket (STOMP) connection to `reddit-api` (`/api/v1/ws`, through Traefik). After a vote or a new post `reddit-api`
sends a small event to all connected browsers, so lists update without a reload. Details: [real-time updates](realtime.md).

**Notification delivery**: `reddit-api` publishes a domain event (`post.liked`, `post.commented`) to RabbitMQ instead of calling
`notification-service-api` directly - this keeps the like/comment request fast and independent of whether `notification-service-api` is up.
`notification-service-api` consumes the event and persists a row per recipient in its own schema on the same Postgres instance (no separate DB
container needed). The frontend polls `GET /notifications` through Traefik (same JWT) to render the notifications panel - simpler to build
and observe than WebSocket/SSE push for an MVP; real-time push is a possible later upgrade, independent of the RabbitMQ decision above.
