# Sessions: current state and where it breaks

**Backend (`reddit-api`): stateless, no sessions in memory.** `SecurityConfig` uses `SessionCreationPolicy.STATELESS`, CSRF is off and no
`HttpSession` is used. Every request carries a JWT (`Authorization: Bearer`) that the API validates with the public keys of Keycloak.
A new Pod, a crash or a rollout loses nothing, and with several replicas any Pod can serve any request.

**Login session: lives in Keycloak, not in our code.** The Angular app (`keycloak-js`, `check-sso`) keeps the access token only in the browser.
When the token expires or the page reloads, it asks Keycloak again using the Keycloak session cookie. So the session that matters is the Keycloak session.
Keycloak runs with two replicas. They form one Infinispan cluster (they find each other through the database, `jdbc-ping`) and share
their session caches, and Keycloak 26 also stores user sessions in its database (`keycloak` in the PostgreSQL cluster `cluster-postgresql`).

## What happens when something is replaced

**1. A `reddit-api` Pod is replaced.** REST requests go to the other replica. The WebSocket connections to the lost Pod close, the
frontend reconnects after 5 seconds (usually to the other replica) and reloads the post list, so no data is lost, but there are no live
updates during that gap (tested, [high-availability.md](high-availability.md#tests)).

**2. A Keycloak Pod is replaced.** The other replica serves logins and token refreshes, and it already has the sessions.
Tested on 2026-12-14: both Keycloak Pods were killed one after the other, the user stayed logged in after a page reload each time.

**3. Live updates with two `reddit-api` replicas.** Until week 13 every Pod had its own in-memory message broker, so an event reached only
the browsers on the same Pod. Now RabbitMQ delivers the events to all replicas (tested), see [realtime.md](realtime.md).

**4. The database fails over.** Keycloak and the API cannot read or write until the standby is promoted (tested: 7-30 s).
Issued tokens keep working, because the API checks them without calling Keycloak or the database. A login started in that time fails
and has to be repeated (predicted).

**5. The Keycloak data is lost** (database or namespace deleted): all users and sessions are gone, and the realm is imported again with
new signing keys, so old tokens are rejected (predicted).
