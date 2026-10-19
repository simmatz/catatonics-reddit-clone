# Real-time updates

Votes and new posts show up for all users without reloading the page.

## Technology

- **WebSocket** with the **STOMP** messaging protocol.
- Backend: `reddit-api` with Spring (`spring-boot-starter-websocket`) and its built-in in-memory message broker.
- Frontend: `@stomp/stompjs` in `PostLiveService`.
- Endpoint: `/api/v1/ws`. It is under `/api/v1`, so it uses the same Traefik route as the REST API and needs no extra configuration.

The WebSocket lives in `reddit-api` and not in `notification-service-api`: live updates are short-lived broadcasts to everybody
that need no storage, while notifications are stored per user. `reddit-api` already knows about every vote and post.

## How it works

```text
vote / create post
      │
VoteService / PostService      saves to the database and publishes a PostEvent (Spring event)
      │
PostEventBroadcaster           after the transaction is committed: sends it to /topic/posts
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

| eventType | When                             | voteCount             | Reaction in the browser                                                        |
|-----------|----------------------------------|-----------------------|--------------------------------------------------------------------------------|
| `VOTE`    | someone voted                    | new total of the post | the number on the post is replaced                                             |
| `CREATED` | a post was created               | `null`                | shown at once at the top of the list, otherwise a "N new posts" button appears |
| `HIDDEN`  | a post was hidden (made private) | `null`                | the post is removed from the list                                              |

`voteCount` is the new total, not "+1". If an event is lost or arrives late, the next one still shows the correct number.

### Frontend behaviour

- A vote event only changes the number. The order of the list is not changed, so posts do not jump while the user reads.
- New posts are handled depending on where the user is:
    - at the top of the list: the first page is reloaded at once, so the new post appears on top and the other posts stay where they are;
    - further down: nothing moves. A button "N new posts" appears, and a click reloads the first page and scrolls to the top. If the user scrolls back to the top without clicking, the new posts are shown automatically.
- Events about the user's own vote arrive as well; this is harmless, because every event carries the final value.
- When the connection is lost and restored, the list is reloaded from the first page, because events sent in the meantime were missed.

## Security

- Anonymous users may connect (anonymous browsing is allowed) and receive the public topic.
- A logged-in user sends the JWT in the `Authorization` header of the STOMP `CONNECT` frame. It is validated like for REST requests. An invalid token rejects the connection.
- Clients are not allowed to send any message (`SEND` frames are rejected). Otherwise anybody could fake events for all users.
- Allowed origins are the same as for REST (`CORS_ALLOWED_ORIGINS`).
- For events meant for one user only there is the queue `/user/queue/posts` (needs a logged-in user, the name comes from `preferred_username`).

## Limitations

- The broker is in memory, so it works with one `reddit-api` instance. With several instances a broker like RabbitMQ would be needed.
- Events are not stored. What a browser misses while it is disconnected, it will not receive later. That is why the frontend reloads the list after it reconnects.
- Deploying `reddit-api` closes all connections. The client reconnects automatically every 5 seconds.
