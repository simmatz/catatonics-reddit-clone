# Distributed tracing

`reddit-api` sends a trace of every API request to the VictoriaTraces of the course. In Grafana: data source
**VictoriaTraces (Tempo)**, **Drilldown -> Traces**, service `reddit-api-staging` or `reddit-api-prod`.
The course keeps traces for 3 days, so the screenshots below are the lasting evidence.

## What a trace contains

| Span                                                            | Kind     | Created by                                                                        |
|-----------------------------------------------------------------|----------|-----------------------------------------------------------------------------------|
| `GET /api/v1/posts`, `POST /api/v1/posts/{postId}/vote/up`, ... | server   | servlet filter of `opentelemetry-spring-webmvc-6.0`, named after the route        |
| `SELECT reddit.posts`, `DELETE reddit.votes`, ...               | client   | `opentelemetry-jdbc`, which wraps the connection pool of JPA and the repositories |
| `S3 PutObject`, `S3 GetObject`, `S3 DeleteObject`               | client   | our code in `MinioFileStorageService` (see below why)                             |
| `cast-vote`                                                     | internal | our code in `VoteService`, the custom span                                        |

- Only requests to `/api/*` are traced. The probes (`/healthz`, `/readyz`) would add a trace every few seconds and are left out.
- The filter runs before Spring Security, so the server span also covers the token check.
- The WebSocket handshake (`/api/v1/ws`, status `101`) has no controller route, so its span is named only `GET`.

## Approach: SDK in code

We set up the OpenTelemetry SDK in the application (approach A of the course):

- `reddit-api` already used the OpenTelemetry SDK in code for its metrics (`OpenTelemetryConfig`, `MetricsInterceptor`, `/metrics` on port 9464).
  With the agent the process would have had two OpenTelemetry setups: ours for metrics and the agent for traces.
- The agent adds memory and start-up time, and `reddit-api` has a limit of 640Mi and 350m CPU.
- In code we decide which instrumentation runs. The instrumentation libraries also record HTTP and database metrics, which would duplicate the
  metrics of `MetricsInterceptor`. The tracing SDK therefore exports no metrics (`otel.metrics.exporter=none`), and `/metrics` stays exactly as before.

Libraries (`backend/reddit-api/build.gradle`): `opentelemetry-sdk-extension-autoconfigure`, `opentelemetry-exporter-otlp`,
`opentelemetry-spring-webmvc-6.0`, `opentelemetry-jdbc`. The instrumentation libraries are version 2.28.0, the release built for our
OpenTelemetry SDK 1.62.0 (newer releases need a newer SDK). The library for Spring MVC 6 works with Spring 7: the server spans get the route names.

Code: `OpenTelemetryConfig` (SDK, exporter, sampler), `TracingConfig` (filter, JDBC, `Tracer`), `RootClientSpanSampler`.
The SDK has a batch span processor and is closed when the application stops, so the last spans are still sent.

## Custom span `cast-vote`

`VoteService.castVote` decides whether a vote is added or, when the user votes the same way again, taken back. The span is around this decision:

- attributes `post.id`, `vote.direction` (`up` or `down`) and `vote.result` (`added` or `removed`);
- the SQL statements of the vote are its children, so one look shows how long the voting logic took and which statements it ran;
- an error (for example a post that does not exist) is recorded on it with `recordException` and the status `ERROR`.

Votes are the most frequent write of the application and part of the load test, so this is where a slow write shows up first.
`VoteServiceTest` checks the attributes and the recorded error.

## Calls to Silo

The MinIO client accepts only an `OkHttpClient`, while the OkHttp instrumentation gives a wrapped `Call.Factory`, so it cannot be used.
`MinioFileStorageService` therefore creates a client span per call (`S3 GetObject` and others, attributes `aws.s3.bucket`, `aws.s3.key`).
`GetObject` ends when the response headers arrive; the image itself is streamed to the browser after that.

## Sampling

Every request is recorded (parent-based sampler). The only exception: an outgoing call without a request around it is not recorded
(`RootClientSpanSampler`). Without it, the post count that `PostMetricsCollector` reads from the database every minute appeared as a
one-span trace `SELECT reddit.posts` per Pod and minute. These traces stopped when the sampler was deployed to staging at about 21:08 on 2026-12-15
([tracing-staging-and-prod.png](../performance/evidence/tracing-staging-and-prod.png), the regular bars of `reddit-api-staging`).
The load tests stay under 50 requests per second, so recording everything is affordable.

## Exporter configuration

`OpenTelemetryConfig` reads the standard `OTEL_*` environment variables. Without them, for example locally and in the tests, nothing is exported.
The Helm chart (`catdevops26-helm`, `reddit/templates/reddit-api-deployment.yaml`) sets them:

| Variable                                      | Staging                                                                         | Production        |
|-----------------------------------------------|---------------------------------------------------------------------------------|-------------------|
| `OTEL_SERVICE_NAME`                           | `reddit-api-staging`                                                            | `reddit-api-prod` |
| `OTEL_RESOURCE_ATTRIBUTES`                    | `deployment.environment.name=staging`                                           | `...=prod`        |
| `OTEL_TRACES_EXPORTER`                        | `otlp`                                                                          | the same          |
| `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT`          | `https://metrics.kubernetes.devops.cs.ut.ee/catatonics/opentelemetry/v1/traces` | the same          |
| `OTEL_EXPORTER_OTLP_TRACES_PROTOCOL`          | `http/protobuf` (the course endpoint does not accept gRPC)                      | the same          |
| `OTEL_METRICS_EXPORTER`, `OTEL_LOGS_EXPORTER` | `none`                                                                          | the same          |

- Both environments send to the same tenant of our team (`catatonics` in the path) and differ by the service name.
- The service name comes from `environment` in `values-staging.yaml` and `values-prod.yaml`, the endpoint from `tracing.endpoint` in `values.yaml`.
- The endpoint needs no credentials. It only accepts data: traces can be read only in Grafana.

## Checking it

1. Use the application (open the posts, vote, open a post with an image).
2. Grafana, **Drilldown -> Traces**, filter `resource.service.name = reddit-api-staging`, tab **Traces**.
3. Open a trace of `GET /api/v1/posts`: the `SELECT` spans must be its children, each with its own duration.

Tested on 2026-12-15 (staging, and production after the deploy):

| Trace                                 | Trace ID                           | Result                                                                   | Screenshot                                                                               |
|---------------------------------------|------------------------------------|--------------------------------------------------------------------------|------------------------------------------------------------------------------------------|
| `GET /api/v1/posts`                   | `815f2125a6c39e864c6ad265a29e96f9` | 4 `SELECT` children (posts, votes, post_images, subreddits)              | [tracing-staging-get-posts.png](../performance/evidence/tracing-staging-get-posts.png)   |
| `POST /api/v1/posts/{postId}/vote/up` | `4584a8a09fff04e60cc36e585b2e463b` | `cast-vote` with `SELECT`, `DELETE`, `SELECT` children (vote taken back) | [tracing-staging-vote.png](../performance/evidence/tracing-staging-vote.png)             |
| `GET /api/v1/posts/{postId}/image`    | `2fec39e09470f926a57658fe8d543f67` | `SELECT` children and `S3 GetObject`                                     | [tracing-staging-image.png](../performance/evidence/tracing-staging-image.png)           |
| WebSocket handshake                   | `888107ae4196865c1aa224a81ded514f` | server span `GET`, status `101`                                          | [tracing-staging-websocket.png](../performance/evidence/tracing-staging-websocket.png)   |
| List of traces                        | -                                  | route names of the server spans                                          | [tracing-staging-trace-list.png](../performance/evidence/tracing-staging-trace-list.png) |
| Staging and production                | -                                  | both services `reddit-api-staging` and `reddit-api-prod` send traces     | [tracing-staging-and-prod.png](../performance/evidence/tracing-staging-and-prod.png)     |

## Limits

- Not every part of a request has a span: the token check, Hibernate outside SQL statements, the commit of the transaction and sending the live
  update to RabbitMQ show up only as gaps. In the first requests after a Pod start (for example `GET /api/v1/posts`, 1.3 s, of which the SQL took
  less than 40 ms) most of the time is in such a gap.
- Only `reddit-api` is traced. The frontend, Keycloak, RabbitMQ and Silo send no traces of their own.
