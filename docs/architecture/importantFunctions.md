# Important function signatures

The backend contains several service classes that implement the main application logic.
Some important functions are shown below.

### PostService

```java
PostResponse createPost(CreatePostRequest request, UUID authorId);
```

`createPost`: creates a new post for the specified author (`authorId`)

```java
PostResponse getPost(Long postId);
```

`getPost`: retrieves a post by given `postId`

```java
PostPageResponse listPosts(String cursor, int limit);
```

`listPost`: returns a `cursor`-paginated list of posts with a given `limit`ed number of posts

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

`upvote`: adds or removes an upvote for a user (`userId`) on a post (`postId`) depending on the users existing vote.

```java
VoteCountResponse downvote(Long postId, UUID userId);
```

`downvote`: similar to upvote for the downvote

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
