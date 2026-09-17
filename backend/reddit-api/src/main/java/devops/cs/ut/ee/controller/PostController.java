package devops.cs.ut.ee.controller;

import devops.cs.ut.ee.dto.request.CreatePostRequest;
import devops.cs.ut.ee.dto.response.ErrorResponse;
import devops.cs.ut.ee.dto.response.PostResponse;
import devops.cs.ut.ee.service.PostService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/posts")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
public class PostController {

    private final PostService postService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
        summary = "Create a text post",
        description =
            "Creates a new post in the given subreddit. The author is taken from the caller's "
                + "JWT 'sub' claim, not from the request body.")
    @ApiResponses({
        @ApiResponse(
            responseCode = "201",
            description = "Post created",
            content = @Content(schema = @Schema(implementation = PostResponse.class))),
        @ApiResponse(
            responseCode = "400",
            description = "Validation failed (blank title/body, missing subredditId, etc.)",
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
        return postService.createPost(request, authorId);
    }
}
