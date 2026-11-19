# Sessions: current state and where it breaks

**Backend (`reddit-api`): stateless, no sessions in memory.** `SecurityConfig` uses `SessionCreationPolicy.STATELESS`, CSRF is off and no
`HttpSession` is used. Every request carries a JWT (`Authorization: Bearer`) that the API validates with the public keys of Keycloak.
A new Pod, a crash or a rollout loses nothing, and with several replicas any Pod can serve any request.

**Login session: lives in Keycloak, not in our code.** The Angular app (`keycloak-js`, `check-sso`) keeps the access token only in the browser.
When the token expires or the page reloads, it asks Keycloak again using the Keycloak session cookie. So the session that matters is the Keycloak session.
Keycloak runs with one replica (`replicas: 1`) and its database (`reddit-keycloak-db`) has a persistent volume (Longhorn).

## Where it breaks

**1. Live updates are lost with more than one `reddit-api` replica.**
The WebSocket messages are sent through an in-memory broker that exists separately in every Pod.
With two replicas, an event such as a vote or a new post reaches only the browsers connected to the Pod that handled the request.
All other users do not get the update, and nothing reports an error.

**2. Keycloak holds the login sessions and runs as a single replica.**
While the Keycloak Pod restarts, nobody can log in or refresh a token, and a login that is in progress fails.
Tokens that were already issued keep working until they expire, because the API checks them without calling Keycloak.
With more than one Keycloak replica, the Pods would also need a shared session cache. Without it, a user whose requests land on different Pods can be logged out or get login errors.

**3. WebSocket connections are lost whenever a Pod is replaced.**
On every rollout, crash or node drain, the connections to that Pod are closed and the live updates stop.
The frontend reconnects after 5 seconds and reloads the post list, so no data is lost, but users see no live updates during that gap.
