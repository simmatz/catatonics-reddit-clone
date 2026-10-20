# Important function signatures

The backend contains several service classes that implement the main application logic.
Some important functions are shown below.

### PostService

```java
PostResponse createPost(CreatePostRequest request, UUID authorId, String authorName);
```

`createPost`: creates a new post for the specified author (`authorId`, `authorName`: both come from the JWT) and publishes a `CREATED` event for the live update

```java
PostResponse getPost(Long postId, UUID authorId);
```

`getPost`: retrieves a post by given `postId`. A private post is returned only if `authorId` (the caller, `null` if not logged in) is its author, otherwise it behaves as if the post does not exist

```java
PostPageResponse listPosts(String cursor, int limit);
```

`listPost`: returns a `cursor`-paginated list of public posts with a given `limit`ed number of posts

```java
PostResponse makePostPrivate(Long postId, UUID authorId);
```

`makePostPrivate`: hides the post from everybody except its author (`authorId` must be the author) and publishes a `HIDDEN` event

```java
List<PostResponse> getMyPosts(UUID authorId);
```

`getMyPosts`: returns all posts of the user (`authorId`), including private ones

### PostImageService

```java
void uploadImage(Long postId, UUID requesterId, MultipartFile file);
```

`uploadImage`: validates and stores an image-`file` for a post(`postId`). The `requesterId` is used to validate, that the user owns the post.

```java
StoredFile downloadImage(Long postId);
```

`downloadImage`: retrieves the stored image for a post(`postId`)

### VoteService

```java
VoteCountResponse upvote(Long postId, UUID userId);
```

`upvote`: adds an upvote for a user (`userId`) on a post (`postId`). If the user already has a vote on this post (up or down), the vote is removed instead.
After every change a `VOTE` event with the new total is published.

```java
VoteCountResponse downvote(Long postId, UUID userId);
```

`downvote`: same as upvote, but adds a downvote

```java
VoteCountResponse getVoteCount(Long postId);
```

`getVoteCount`: returns the current vote count (upvotes-downvotes) for a post(`postId`)

### FileStorageService

```java
void upload(String key, InputStream data, long size, String contentType);
```

`upload`: stores a file using its InputStream `data`, the specified `key`, the `size` and `contentType`

```java
StoredFile download(String key);
```

`download`: retrieves a stored file using its storage `key`

```java
void delete(String key);
```

`delete`: deletes the file specified by `key`

### PostEventBroadcaster

```java
void onPublic(PostEvent event);
```

`onPublic`: after the database transaction is committed, sends the `event` to all browsers subscribed to `/topic/posts`
