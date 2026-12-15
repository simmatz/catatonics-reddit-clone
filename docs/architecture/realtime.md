# Real-time updates

Votes and new posts show up for all users without reloading the page.

## Technology

- **WebSocket** with the **STOMP** messaging protocol.
- Backend: `reddit-api` with Spring (`spring-boot-starter-websocket`). The messages go through **RabbitMQ** (STOMP plugin), which Spring uses
  as a *broker relay* (`enableStompBrokerRelay` in `WebsocketConfig`).
- Frontend: `@stomp/stompjs` in `PostLiveService`.
- Endpoint: `/api/v1/ws`. It is under `/api/v1`, so it uses the same Traefik route as the REST API and needs no extra configuration.

The WebSocket lives in `reddit-api`: it already knows about every vote and post, and live updates are short-lived broadcasts that need no storage.

Why RabbitMQ: until week 13 the broker was the in-memory broker of Spring, which exists separately in every `reddit-api` Pod.
With two replicas an event reached only the browsers connected to the replica that handled the request. With the relay every replica
publishes to RabbitMQ and forwards the subscriptions of its browsers there (tested with two tabs on different replicas,
see [high-availability.md](high-availability.md#tests)). Locally RabbitMQ runs in `infra/docker-compose.yml`, in the cluster as the
Deployment `rabbitmq` of the Helm chart.

## How it works

```text
vote / create post / change post visibility
      │
VoteService / PostService      saves to the database and publishes a PostEvent (Spring event)
      │
PostEventBroadcaster           after the transaction is committed: sends it to /topic/posts
      │
RabbitMQ                       delivers it to every subscription of /topic/posts, whichever reddit-api replica it came through
      │
all connected browsers         PostLiveService receives it, the post list reacts
```

The event is sent only after the commit, so a client never hears about a change that is not in the database yet.

### Events

Topic: `/topic/posts` (public, everybody can subscribe).

```json
{
  "eventType": "VOTE",
  "postId": 42,
  "voteCount": 5
}
```

| eventType        | When                                   | voteCount             | Reaction in the browser                                                        |
|------------------|----------------------------------------|-----------------------|--------------------------------------------------------------------------------|
| `VOTE`           | someone voted                          | new total of the post | the number on the post is replaced                                             |
| `CREATED`        | a post was created                     | `null`                | shown at once at the top of the list, otherwise a "N new posts" button appears |
| `HIDDEN`         | a post was hidden (made private)       | `null`                | the post is removed from the list                                              |
| `PUBLISHED`      | a private post was made public         | `null`                | the post is automatically added back to the public feed |
| `IMAGE_UPLOADED` | a post was created with image uploaded | `null`                | image appears automatically for a new post                                     |

`voteCount` is the new total, not "+1". If an event is lost or arrives late, the next one still shows the correct number.

### Frontend behaviour

- A vote event only changes the number. The order of the list is not changed, so posts do not jump while the user reads.
- New posts are handled depending on where the user is:
    - at the top of the list: the first page is reloaded at once, so the new post appears on top and the other posts stay where they are;
    - further down: nothing moves. A button "N new posts" appears, and a click reloads the first page and scrolls to the top. If the user scrolls back to the top without clicking, the new posts are shown automatically.
- Events about the user's own vote arrive as well; this is harmless, because every event carries the final value.
- When the connection is lost and restored, the list is reloaded from the first page, because events sent in the meantime were missed.
- When a post is made private (`HIDDEN`), it is removed from the public feed.
- When a private post is made public (`PUBLISHED`), the public feed is updated so the post becomes visible again.

## Security

- Anonymous users may connect (anonymous browsing is allowed) and receive the public topic.
- All clients receive the same public events, so no login or token is needed to connect.
- A post that was made private is announced with `HIDDEN` (only its id).
- Clients are not allowed to send any message (`SEND` frames are rejected). Otherwise anybody could fake events for all users.
- Allowed origins are the same as for REST (`CORS_ALLOWED_ORIGINS`).

## Limitations

- **RabbitMQ runs as one replica.** While it is down (tested: about 15 s), events are not sent. `PostEventBroadcaster` logs a warning
  instead of failing the request, so the post or vote itself is saved. The replicas and the browsers reconnect on their own.
- Events are not stored. What a browser misses while it is disconnected, it will not receive later. That is why the frontend reloads the list after it reconnects.
- Replacing a `reddit-api` Pod closes the connections of the browsers on it. The client reconnects automatically after 5 seconds,
  usually to the other replica.
