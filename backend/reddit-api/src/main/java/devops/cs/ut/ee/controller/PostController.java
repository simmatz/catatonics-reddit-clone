package devops.cs.ut.ee.controller;

import devops.cs.ut.ee.dto.request.CreatePostRequest;
import devops.cs.ut.ee.dto.response.ErrorResponse;
import devops.cs.ut.ee.dto.response.PostPageResponse;
import devops.cs.ut.ee.dto.response.PostResponse;
import devops.cs.ut.ee.service.PostService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/posts")
@RequiredArgsConstructor
public class PostController {

    private final PostService postService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @SecurityRequirement(name = "bearerAuth")
    @Operation(
        summary = "Create a text post",
        description =
            "Creates a new post in the given subreddit. The authorID is taken from the caller's "
                + "JWT 'sub' claim, not from the request body.AuthorName comes from the 'preferred_username' claim")
    @ApiResponses({
        @ApiResponse(
            responseCode = "201",
            description = "Post created",
            content = @Content(schema = @Schema(implementation = PostResponse.class))),
        @ApiResponse(
            responseCode = "400",
            description =
                "Validation failed (blank title, whitespace-only body, missing subredditId, etc.)",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(
            responseCode = "401",
            description = "Missing or invalid bearer token",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(
            responseCode = "404",
            description = "subredditId does not refer to an existing subreddit",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public PostResponse createPost(
        @Valid @RequestBody CreatePostRequest request,
        @AuthenticationPrincipal Jwt jwt
    ) {
        var authorId = UUID.fromString(Objects.requireNonNull(jwt.getSubject()));
        var authorName = jwt.getClaimAsString("preferred_username");
        return postService.createPost(request, authorId, authorName);
    }

    @GetMapping
    @Operation(
        summary = "List posts",
        description =
            "Public, no bearer token required. Cursor-paginated feed of posts, newest first."
                + " Pass the previous response's "
                + "'nextCursor' to fetch the next page; omit it to get the first page.")
    @ApiResponses({
        @ApiResponse(
            responseCode = "200",
            description = "Page of posts",
            content = @Content(schema = @Schema(implementation = PostPageResponse.class))),
        @ApiResponse(
            responseCode = "400",
            description = "cursor is not a valid opaque cursor, or limit is out of range",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public PostPageResponse listPosts(
        @Parameter(description = "Opaque cursor from a previous response's 'nextCursor'")
        @RequestParam(required = false)
        String cursor,
        @Parameter(description = "Max posts to return")
        @RequestParam(defaultValue = "20")
        @Min(1)
        @Max(100)
        int limit,
        @AuthenticationPrincipal Jwt jwt
    ) {
        UUID userId = jwt != null ? UUID.fromString(jwt.getSubject()) : null;
        return postService.listPosts(cursor, limit, userId);
    }

    @GetMapping("/{postId:[0-9]+}")
    @Operation(
        summary = "Get a single post by id",
        description = "Public, no bearer token required. Returns single post by post id.")
    @ApiResponses({
        @ApiResponse(
            responseCode = "200",
            description = "The post",
            content = @Content(schema = @Schema(implementation = PostResponse.class))),
        @ApiResponse(
            responseCode = "404",
            description = "No post with this id exists",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public PostResponse getPost(
        @PathVariable Long postId,
        @AuthenticationPrincipal Jwt jwt
    ) {
        UUID userId = jwt != null ? UUID.fromString(jwt.getSubject()) : null;
        return postService.getPost(postId, userId);
    }

    @PatchMapping("/{postId}/private")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Make a post private")
    public PostResponse makePostPrivate(@PathVariable Long postId,
                                        @RequestParam boolean isPrivate,
                                        @AuthenticationPrincipal Jwt jwt) {
        var authorId = UUID.fromString(Objects.requireNonNull(jwt.getSubject()));
        return postService.makePostPrivate(postId, authorId, isPrivate);
    }

    @GetMapping("/mine")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "Get current user's posts")
    public List<PostResponse> getMyPosts(@AuthenticationPrincipal Jwt jwt) {
        var authorId = UUID.fromString(Objects.requireNonNull(jwt.getSubject()));
        return postService.getMyPosts(authorId);
    }
}
