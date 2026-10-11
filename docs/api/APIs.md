# API documentation

**Contents**

[Overview](#overview)<br>
[Authentication](#authentication-jwt-via-keycloak)<br>
[Reddit API](#reddit-api)<br>
[Posts](#posts)<br>
[Images](#images)<br>
[Votes](#votes)<br>
[Notification API](#notification-api)<br>
[Error handling](#error-handling)<br>
[Interactive documentation](#interactive-documentation)

## Overview

This project uses two different independent APIs in its backend. Both communicate via HTTP and JSON.

| Service          | Port | Description                                                                       |
|------------------|------|-----------------------------------------------------------------------------------|
| Reddit API       | 8081 | Used to manage posts (creating, retrieving, listing) and the connected resources. |
| Notification API | 8082 | Handles notifications in the application                                          |

## Authentication (JWT via Keycloak)

Both `reddit-api` and `notification-service-api` validate JWTs as OAuth2 resource servers (`spring-boot-starter-oauth2-resource-server`),
independently, against the same Keycloak realm - the shared piece isn't a shared code module, it's a single source of truth for the *value*: the `KEYCLOAK_ISSUER_URI`
env var, set once in the root `.env`, that both services' `application.yml` read via
`${KEYCLOAK_ISSUER_URI}` (the fallback default is why this works even when running as local Gradle
processes that don't load `.env` themselves).

The `reddit` realm is provisioned automatically on Keycloak startup (`--import-realm`) - no manual admin-console clicking required.
Locally, Keycloak runs in dev mode with `infra/keycloak/realm-reddit.json`, which includes:

- a public client `reddit-app` (for the future Angular SPA login flow, redirect to `http://localhost:4200`)
- a test user (`testuser` / `testuser`) for local testing of protected endpoints without building the login flow first

In production Keycloak runs in production mode under `/auth` and uses `infra/keycloak/realm-reddit-prod.json`: no test user,
self-registration enabled, password policy (8+ characters, upper/lower case, digit, special character), redirect URIs only for the
production host. The realm is imported only when it does not exist yet; to re-import it, delete the Keycloak database volume.

Protected endpoints require a Bearer token. Public endpoints are explicitly permitted by the application's security configuration.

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

#### <u>Create post</u>

Creates a new post for an authenticated user.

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
  "authorName": "ExampleUser"
}
````

**Request fields**

| Field       | Type   | Description                                                         | Required |
|-------------|--------|---------------------------------------------------------------------|----------|
| title       | string | Title of the post                                                   | yes      |
| body        | string | text body containing posts content                                  | no       |
| subredditId | long   | Id of the subreddit the post gets posted in                         | yes      |
| authorName  | string | Display name of the author. Has a maximum length of 100 characters. | no       |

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
  "createdAt": "2026-09-22T14:30:00"
}
````

**Response fields**

| Field         | Type    | Description                                        |
|---------------|---------|----------------------------------------------------|
| id            | long    | PostId                                             |
| title         | string  | Title of the post                                  |
| body          | string  | text body containing posts content                 |
| authorId      | UUID    | Id of the authoring user                           |
| authorName    | string  | Display name of the author, if provided            |
| subredditName | string  | Name of the subreddit this post belongs to         |
| voteCount     | long    | Upvotes - downvotes                                |
| hasImage      | boolean | Indicates whether the post has an associated image |
| createdAt     | string  | When the post was created                          |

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

**Authentication**: Not required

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
  "createdAt": "2026-09-22T14:30:00"
}
````

**Response fields**

| Field         | Type    | Description                                        |
|---------------|---------|----------------------------------------------------|
| id            | long    | PostId                                             |
| title         | string  | Title of the post                                  |
| body          | string  | text body containing posts content                 |
| authorId      | UUID    | Id of the authoring user                           |
| authorName    | string  | Display name of the author, if provided            |
| subredditName | string  | Name of the subreddit this post belongs to         |
| voteCount     | long    | Upvotes - downvotes                                |
| hasImage      | boolean | Indicates whether the post has an associated image |
| createdAt     | string  | When the post was created                          |

### Images

The Image endpoints provide functionality for uploading and retrieving images associated with posts.
Images are stored separately from the post data using the application's object storage. The database stores the image metadata and a reference to the stored object, while the actual image data is stored in Silo using its S3-compatible object storage interface.
The application detects the actual file format from the file content instead of relying only on the declared Content-Type.

#### <u>Upload image</u>

Uploads an image for an existing post. Allowed image formats are JPEG, PNG and GIF. Maximum file size is 5 MB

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

#### <u>Upvote post</u>

Adds upvote option to a post for an authenticated user.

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

Adds downvote option to a post for an authenticated user.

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

## Notification API

The notification API is intended to be responsible for any notification functionality in this project.

As of now (End of phase 1) it is not used and will be documented as soon as these endpoints are implemented.

## Error handling

The Reddit API returns errors in JSON format containing a timestamp and an error message.

**Example ErrorResponse**

````JSON
{ 
  "timestamp": "2026-09-22T12:30:00",
  "message": "Post 42 not found"
}
````

**Fields**

| Field     | Type   | Description                       |
|-----------|--------|-----------------------------------|
| timestamp | string | Date and time of error occurrence |
| message   | string | Error description                 |

### HTTP status codes

The Reddit API includes its own GlobalExceptionHandler which handles the following

**400**: Bad request - returns when request data is invalid. (failed request validation, value outside of limit ranges)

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

``
http://localhost:8081/swagger-ui/index.html
``
into your browser.

The generated OpenAPI specification is available at:

``
http://localhost:8081/v3/api-docs
``

### Notification API

Is also available when the service running locally (port 8082). Keep in mind that as of now this service is not exposing any endpoints therefore there is no notification specific API operation inside Swagger UI yet.

**Swagger UI**:

``http://localhost:8082/swagger-ui/index.html``

**OpenAPI**:

``http://localhost:8082/v3/api-docs``

### Authentication

The Swagger UI and OpenAPI specification endpoints are publicly accessible and do not require authentication. Other protected endpoints require a valid JWT issued by Keycloak.
