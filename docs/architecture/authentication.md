# Authentication

We do not implement authentication ourselves. Keycloak (OpenID Connect) is the identity provider: it stores users, hashes passwords,
shows the login and registration pages and issues JWTs. `reddit-api` only checks the JWT.

## Registration

Self-registration is enabled in the `reddit` realm. The "Sign Up" button redirects the user to the Keycloak registration page.
In production the realm has a password policy: at least 8 characters, with an upper case letter, a lower case letter, a digit and a special character.
Brute-force protection is on, so repeated failed logins lock the account temporarily.

The realm files are `infra/keycloak/realm-reddit.json` (local, has a test user) and `reddit/files/realm-reddit-prod.json` of the Helm chart in `catdevops26-helm` (production, no users).

## Login and sessions

1. The user clicks "Log In". The Angular app (`keycloak-js`) redirects to Keycloak (authorization code flow, public client `reddit-app`).
2. After login Keycloak redirects back to the app with a code, and the app exchanges it for an access token (JWT).
3. The app adds the token as `Authorization: Bearer <token>` to requests for `/api/v1/...` that require authentication.
4. `reddit-api` validates the signature and the issuer of the token. It keeps no sessions and sets no cookies, so it is stateless (and CSRF protection is switched off, because no cookie is used for authentication).

The login session itself lives in Keycloak. When the page is loaded, the app checks silently (`check-sso`, hidden iframe `silent-check-sso.html`)
whether the user still has a Keycloak session, so a reload does not log the user out. Logout redirects to Keycloak, which ends the session.

Direct password login (`grant_type=password`) is disabled in production.

## Anonymous browsing

Reading is public: listing posts, getting a post, its image and its vote count need no token.
A private post is visible only to its author: it is not in the list, and for everybody else `GET /posts/{id}` answers `404`.
Everything else requires a JWT. In the frontend the create page is protected by a route guard,
and clicking a vote button while logged out opens a "Login to proceed" window.

## Password hashing

Passwords are hashed by Keycloak, our code never sees them. We did not change the Keycloak defaults.
In Keycloak 26 the default algorithm is **Argon2**.

Why this is fine for us:

- Argon2 is memory-hard, which makes mass guessing on GPUs expensive, recommended by OWASP for password storage.
- Why to re-invent the bicycle?

## Post ownership

The database stores the owner of every post, also for anonymous ones. The values come from the JWT, never from the request body.

| Column        | Value                                         |
|---------------|-----------------------------------------------|
| `author_id`   | `sub` claim (Keycloak user id), always stored |
| `author_name` | `preferred_username` claim at creation time   |
| `anonymous`   | `true` if the author ticked "Anonymized post" |

For an anonymous post the API hides the author: it returns `authorName: "anonymous"` and `authorId: null`. The real `author_id` stays in the database,
so ownership can still be checked on the server. For example only the author can attach an image to a post (`403` otherwise).

Votes are tracked the same way: one row per user and post (`votes.user_id` = `sub`), see [database](database.md).

## Where to find it in the code

| What                                 | Where                                          |
|--------------------------------------|------------------------------------------------|
| Public and protected endpoints, CORS | `reddit-api/.../config/SecurityConfig.java`    |
| Keycloak setup in the frontend       | `reddit-app/src/app/app.config.ts`             |
| Route guard                          | `reddit-app/src/app/core/guards/auth.guard.ts` |
| Production deployment of Keycloak    | [deployment](../cicd/deployment.md)            |
