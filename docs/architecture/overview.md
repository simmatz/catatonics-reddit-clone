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
        DB[("Postgres<br/><small>Data store</small>")]:::db
        MQ{{"RabbitMQ<br/><small>Message broker (not used yet)</small>"}}:::db
        SILO[("Silo<br/><small>S3-compatible, media files</small>")]:::db
    end

    User --> SPA
    SPA -->|OIDC login| KC
    SPA -->|HTTPS + JWT| TR
    SPA -.->|"WebSocket (STOMP)"| TR
    TR --> API
    API --> DB
    API -->|S3 API| SILO

    classDef person fill:#08427b,stroke:#052e56,color:#fff
    classDef container fill:#438dd5,stroke:#2e6295,color:#fff
    classDef db fill:#2e6295,stroke:#1c3f5c,color:#fff
```

Traefik is the only container with public ports (80/443). The SPA, the API (`/api/v1`) and Keycloak (`/auth/realms/reddit`) are reached through it;
Postgres, RabbitMQ and Silo have no public port. `reddit-api` validates the JWT itself against Keycloak's JWKS endpoint, so a network-isolation
misconfiguration alone isn't enough to grant access without a valid token.

**Live updates**: the SPA keeps a WebSocket (STOMP) connection to `reddit-api` (`/api/v1/ws`, through Traefik). After a vote or a new post `reddit-api`
sends a small event to all connected browsers, so lists update without a reload. Details: [real-time updates](realtime.md).
