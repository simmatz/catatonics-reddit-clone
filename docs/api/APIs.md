# API documentation

**Contents**

[Overview](#overview)<br>
[Authentication](#authentication-jwt-via-keycloak)<br>
[Reddit API](#reddit-api)<br>
[Posts](#posts)<br>
[Images](#images)<br>
[Votes](#votes)<br>
[Real-time updates (WebSocket)](#real-time-updates-websocket)<br>
[Error handling](#error-handling)<br>
[Interactive documentation](#interactive-documentation)

## Overview

The backend of this project is the Reddit API. It communicates via HTTP and JSON.

| Service          | Port | Description                                                                       |
|------------------|------|-----------------------------------------------------------------------------------|
| Reddit API       | 8081 | Used to manage posts (creating, retrieving, listing) and the connected resources. |

## Authentication (JWT via Keycloak)

`reddit-api` validates JWTs as an OAuth2 resource server (`spring-boot-starter-oauth2-resource-server`) against the Keycloak realm.
The issuer comes from the `KEYCLOAK_ISSUER_URI` env var, set once in the root `.env`, that `application.yml` reads via `${KEYCLOAK_ISSUER_URI}`.

The `reddit` realm is provisioned automatically on Keycloak startup (`--import-realm`) - no manual admin-console clicking required.
Locally, Keycloak runs in dev mode with `infra/keycloak/realm-reddit.json`, which includes:

- a public client `reddit-app` (for the future Angular SPA login flow, redirect to `http://localhost:4200`)
- a test user (`testuser` / `testuser`) for local testing of protected endpoints without building the login flow first

In production Keycloak runs in production mode under `/auth` and uses `reddit/files/realm-reddit-prod.json` of the Helm chart (`catdevops26-helm` repository): no test user,
self-registration enabled, password policy (8+ characters, upper/lower case, digit, special character), redirect URIs only for the
production host. The realm is imported only when it does not exist yet; to re-import it, delete the Keycloak database volume.

Protected endpoints require a Bearer token. Public endpoints are explicitly permitted by the application's security configuration.
Reading (listing posts, getting a post, an image or a vote count) is public, everything else needs a token.

The service takes the user from the token, never from the request body. `sub` is the user id, `preferred_username` is the display name of the author.

### Get auth token

```bash
TOKEN=$(curl -s -X POST http://localhost:8888/realms/reddit/protocol/openid-connect/token \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "grant_type=password&client_id=reddit-app&username=testuser&password=testuser" | jq -r .access_token)
```

### Make a request with token

```bash
curl -H "Authorization: Bearer $TOKEN" http://localhost:8081/api/v1/whatever
```

## Reddit API

The Reddit API provides functionality for creating, listing and retrieving posts.

Base URL: http://localhost:8081/api/v1

### Posts

#### Create post

Creates a new post for an authenticated user. The author id and name are taken from the token.

**Endpoint**:

```http request
POST /api/v1/posts
```

**Authentication**: Required

**Request**:

Example request schema:

````JSON
{
  "title": "What's your favorite build tool?",
  "body": "Curious what people prefer these days.",
  "subredditId": 1,
  "anonymous": false
}
````

**Request fields**

| Field       | Type    | Description                                                                                 | Required |
|-------------|---------|---------------------------------------------------------------------------------------------|----------|
| title       | string  | Title of the post, at most 100 characters                                                   | yes      |
| body        | string  | text body containing posts content, at most 20000 characters                                | no       |
| subredditId | long    | Id of the subreddit the post gets posted in                                                 | yes      |
| anonymous   | boolean | `true` hides the author in all responses (see below). If omitted, the post is not anonymous | no       |

**Response**
Example response Schema

````JSON
{
  "id": 42,
  "title": "What's your favorite build tool?",
  "body": "Curious what people prefer these days.",
  "authorId": "550e8400-e29b-41d4-a716-446655440000",
  "authorName": "ExampleUser",
  "subredditName": "gradle",
  "voteCount": 0,
  "hasImage": true,
  "isPrivate": false,
  "createdAt": "2026-09-22T14:30:00"
}
````

**Response fields**

| Field         | Type      | Description                                               |
|---------------|-----------|-----------------------------------------------------------|
| id            | long      | PostId                                                    |
| title         | string    | Title of the post                                         |
| body          | string    | text body containing posts content                        |
| authorId      | UUID/null | Id of the authoring user. `null` for anonymous posts      |
| authorName    | string    | Username of the author. `"anonymous"` for anonymous posts |
| subredditName | string    | Name of the subreddit this post belongs to                |
| voteCount     | long      | Upvotes - downvotes                                       |
| hasImage      | boolean   | Indicates whether the post has an associated image        |
| isPrivate     | boolean   | `true` if the author made the post private                |
| createdAt     | string    | When the post was created                                 |

#### <u>List Posts</u>

Returns a cursor-paginated list of posts, showing newest posts on top.

**Endpoint**:

```http request
GET /api/v1/posts
```

**Authentication**: Not required

**Query parameters**:

| parameter | type    | Description                                                   |
|-----------|---------|---------------------------------------------------------------|
| cursor    | string  | Opaque cursor returned as nextCursor by prev. response        |
| limit     | integer | Max number of posts to return (limits: 1 to 100, default: 20) |

The posts are ordered by descending creation time first and descending id second.
Private posts are not included.
The given opaque cursor should stay unchanged by clients.

**Example request**

First request gets a page of 20 items, second one gets the next page.

```http request
GET /api/v1/posts?limit=20

###
GET /api/v1/posts?cursor=<nextCursor>&limit=20  
```

**Response**

```JSON
{
  "posts": [
    {
      "id": 42,
      "title": "What's your favorite build tool?",
      "body": "Curious what people prefer these days.",
      "authorId": "550e8400-e29b-41d4-a716-446655440000",
      "authorName": "ExampleUser",
      "subredditName": "gradle",
      "voteCount": 0,
      "hasImage": true,
      "isPrivate": false,
      "createdAt": "2026-09-22T14:30:00"
    },
    {
      "id": 41,
      "title": "Gradle vs Maven",
      "body": "Which one do you prefer?",
      "authorId": "660e8400-e29b-41d4-a716-446655440000",
      "authorName": "ExampleUser2",
      "subredditName": "gradle",
      "voteCount": 2,
      "hasImage": false,
      "isPrivate": false,
      "createdAt": "2026-09-22T13:45:00"
    }
  ],
  "nextCursor": "eyJjcmVhdGVkQXQiOiIyMDI2LTA5LTIyVDEzOjQ1OjAwIiwiaWQiOjQxfQ",
  "hasMore": true
}
```

**Response fields**

| Field      | Type                  | Description                                           |
|------------|-----------------------|-------------------------------------------------------|
| posts      | array of postResponse | Posts on current page, newest first                   |
| nextCursor | string/null           | cursor for getting next page, null if none            |
| hasMore    | bool                  | **true** if there is another page <br> else **false** |

#### <u>Get Post</u>

Retrieved single post by ID

**Endpoint**:

```http
GET /api/v1/posts/{postId}
```

**Authentication**: Not required for public posts. A private post is returned only to its author (token required), for everybody else the response is `404`.

**Path parameters**:

| Parameter | Type | Description                  |
|-----------|------|------------------------------|
| postId    | long | Unique ID of the post to get |

**Example request**

```http request
GET /api/v1/posts/42
```

**Response**

````JSON
{
  "id": 42,
  "title": "What's your favorite build tool?",
  "body": "Curious what people prefer these days.",
  "authorId": "550e8400-e29b-41d4-a716-446655440000",
  "authorName": "ExampleUser",
  "subredditName": "gradle",
  "voteCount": 0,
  "hasImage": true,
  "isPrivate": false,
  "createdAt": "2026-09-22T14:30:00"
}
````

**Response fields**: the same as in [Create post](#create-post).

#### <u>Make a post private</u>

Hides a post from everybody except its author. The post disappears from the post list of other users, and a `HIDDEN` event is sent. When a post is made 
public again, a `PUBLISHED` event is sent.

**Endpoint**:

```http
PATCH /api/v1/posts/{postId}/private
```

**Authentication**: Required. Only the author of the post can change its visibility.

**Request Parameters:**

| Parameter | Type    | Description                                        |
|-----------|---------|----------------------------------------------------|
| postId    | long    | ID of the post                                     |
| isPrivate | boolean | true makes the post private, false makes it public |

**Response**: the updated post with `"isPrivate": true`.

**Access Control**
Private posts are excluded from the public feed using findByIsPrivateFalseOrderByCreatedAtDescIdDesc().

When a user requests a private post by ID, the backend compares the post's authorID with the authenticated 
user's ID. If they do not match, the API returns `404 Not Found`.

The user's ID is retrieved from the JWT token's sub claim. When changing a post's visibility, the backend checks 
that the authenticated user is the author. Otherwise, the API returns `403 Forbidden`.

#### <u>Get my posts</u>

Returns all posts of the logged-in user, newest first, including the private ones and the anonymous ones (the author is hidden in anonymous posts here as well). The list is not paginated.

**Endpoint**:

```http
GET /api/v1/posts/mine
```

**Authentication**: Required

**Response**: an array of posts, the fields are the same as in [Create post](#create-post).

### Images

The Image endpoints provide functionality for uploading and retrieving images associated with posts.
Images are stored separately from the post data using the application's object storage. The database stores the image metadata and a reference to the stored object, while the actual image data is stored in Silo using its S3-compatible object storage interface.
The application detects the actual file format from the file content instead of relying only on the declared Content-Type.

#### <u>Upload image</u>

Uploads an image for an existing post. Allowed image formats are JPEG, PNG and GIF. Maximum file size is 5 MB.
Only the author of the post can upload an image, otherwise the response is `403`.

**Endpoint**:

```http
POST /api/v1/posts/{postId}/image
```

**Authentication**: Required

**Path parameters**:

| Parameter | Type | Description                              |
|-----------|------|------------------------------------------|
| postId    | long | Unique ID of the post to upload an image |

**Example request**
The request uses multipart/form-data with the form field file.

```http
POST /api/v1/posts/42/image
```

No response body will be returned.

#### <u>Get image</u>

Returns the image of the existing post

**Endpoint**:

```http
GET /api/v1/posts/{postId}/image
```

**Authentication**: Not required

**Path parameters**:

| Parameter | Type | Description                               |
|-----------|------|-------------------------------------------|
| postId    | long | Unique ID of the post to get the image of |

**Example request**

```http
GET /api/v1/posts/42/image
```

The image is returned as raw image data with the detected Content-Type

### Votes

A user has at most one vote per post. If the user already voted on the post, **any** vote request (up or down) removes the existing vote.
There is no switching from up to down in one click: the user removes the vote first and then votes again.

#### <u>Upvote post</u>

Adds an upvote for an authenticated user, or removes the user's existing vote on this post.

**Endpoint**:

```http
POST /api/v1/posts/{postId}/vote/up
```

**Authentication**: Required

**Path parameters**:

| Parameter | Type | Description                      |
|-----------|------|----------------------------------|
| postId    | long | Unique ID of the post to vote on |

**Example request**

```http
POST /api/v1/posts/42/vote/up
```

**Example response**

````json
{
  "count": 6
}    
````

**Response fields**

| Field | Type | Description         |
|-------|------|---------------------|
| count | long | Upvotes - downvotes |

#### <u>Downvote post</u>

Adds a downvote for an authenticated user, or removes the user's existing vote on this post.

**Endpoint**:

```http
POST /api/v1/posts/{postId}/vote/down
```

**Authentication**: Required

**Path parameters**:

| Parameter | Type | Description                      |
|-----------|------|----------------------------------|
| postId    | long | Unique ID of the post to vote on |

**Example request**

```http
POST /api/v1/posts/42/vote/down
```

**Example response**

````json
{
  "count": 4
}    
````

**Response fields**

| Field | Type | Description         |
|-------|------|---------------------|
| count | long | Upvotes - downvotes |

#### <u> Get vote count</u>

Returns the current vote count of an existing post

**Endpoint**:

```http
GET /api/v1/posts/{postId}/votes/count
```

**Authentication**: Not required

**Path parameters**:

| Parameter | Type | Description                                    |
|-----------|------|------------------------------------------------|
| postId    | long | Unique ID of the post to get the vote count of |

**Example request**

```http
GET /api/v1/posts/42/votes/count
```

**Example response**

````json
{
  "count": 4
}    
````

**Response fields**

| Field | Type | Description         |
|-------|------|---------------------|
| count | long | Upvotes - downvotes |

### Real-time updates (WebSocket)

Besides REST, `reddit-api` has a WebSocket endpoint (STOMP protocol) that tells browsers about new votes and new posts.

| What           | Value                                                  |
|----------------|--------------------------------------------------------|
| Endpoint       | `/api/v1/ws` (`ws://localhost:8081/api/v1/ws` locally) |
| Authentication | Not required, the connection is public                 |
| Subscribe to   | `/topic/posts`: public events                          |
| Sending        | Not allowed, clients can only receive                  |

Everybody receives the same events. Private posts never go through the socket, a hidden post is announced only with its id.

Message example:

```JSON
{
  "eventType": "VOTE",
  "postId": 42,
  "voteCount": 5
}
```

| Field     | Type      | Description                                                                                        |
|-----------|-----------|----------------------------------------------------------------------------------------------------|
| eventType | string    | `VOTE` (a vote changed), `CREATED` (a new post) or `HIDDEN` (a post was hidden, e.g. made private) |
| postId    | long      | The post the event is about                                                                        |
| voteCount | long/null | New total of the post for `VOTE`, `null` for the other types                                       |

## Error handling

The Reddit API returns errors in JSON format containing a timestamp, an error code and an error message.

**Example ErrorResponse**

````JSON
{
  "timestamp": "2026-09-22T12:30:00",
  "code": "ENTITY_NOT_FOUND",
  "message": "Post 42 not found"
}
````

**Fields**

| Field     | Type   | Description                                                                                                                                |
|-----------|--------|--------------------------------------------------------------------------------------------------------------------------------------------|
| timestamp | string | Date and time of error occurrence                                                                                                          |
| code      | string | `VALIDATION_ERROR`, `ENTITY_NOT_FOUND`, `INVALID_CURSOR`, `INVALID_FILE`, `FORBIDDEN`, `MAX_UPLOAD_SIZE_EXCEEDED`, `INTERNAL_SERVER_ERROR` |
| message   | string | Error description                                                                                                                          |
| details   | object | Only for some errors, left out if empty                                                                                                    |

### HTTP status codes

The Reddit API includes its own GlobalExceptionHandler which handles the following

**400**: Bad request - returns when request data is invalid. (failed request validation, value outside of limit ranges, invalid cursor or image file)

**403**: Forbidden - the user is logged in but not allowed to do this. (uploading an image to, or making private, a post of another user)

**404**: Not Found - requested resource does not exist. (Non-existing postId)

**413**: Content too large - upload exceeds maximum size limit.

**500**: Internal Server Error - unexpected runtime error. (not exposed to client)

There is another HTTP Error that is handled by Spring Security and therefore isn't using the errorResponse format

**401**: Unauthorized - authentication is required but request does not include a valid JWT. (when using e.g. Create Post)

## Interactive documentation

In the project we have the possibility to use an interactive backend service API documentation generated by SpringDoc OpenAPI with Swagger UI.
Swagger UI can be used to inspect the projects endpoints, requests, responses and authentication requirements.
By using the Authorize button in Swagger UI, you get provided with a valid JWT bearer token and get access to authenticated endpoints.

### Reddit API

You can access the Swagger UI while the reddit api service is running locally (port 8081) by putting

DISCLAIMER: this only works when the application runs locally. Since it's deployed to production environments by now, you won't have access to swagger except you run the backend on your machine.

``
http://localhost:8081/swagger-ui/index.html
``
into your browser.

The generated OpenAPI specification is available at:

``
http://localhost:8081/v3/api-docs
``

### Authentication

The Swagger UI and OpenAPI specification endpoints are publicly accessible and do not require authentication. Other protected endpoints require a valid JWT issued by Keycloak.
