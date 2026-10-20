package devops.cs.ut.ee.controller;

import devops.cs.ut.ee.dto.response.ErrorResponse;
import devops.cs.ut.ee.service.PostImageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/posts/{postId}/image")
public class PostImageController {

    private static final String X_CONTENT_TYPE_OPTIONS_HEADER = "X-Content-Type-Options";
    private static final String NOSNIFF = "nosniff";

    private final PostImageService postImageService;

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @SecurityRequirement(name = "bearerAuth")
    @Operation(
        summary = "Attach an image to a post",
        description =
            "Attaches an image on the post. Only the post's author may call this. "
                + "JPEG, PNG or GIF, up to 5MB; the real format is detected from file content, "
                + "not the declared Content-Type.")
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Image stored"),
        @ApiResponse(
            responseCode = "400",
            description = "Empty file, over the size limit, or not a recognized image format",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(
            responseCode = "401",
            description = "Missing or invalid bearer token",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(
            responseCode = "403",
            description = "Caller is not the post's author",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(
            responseCode = "404",
            description = "No post with this id exists",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public void uploadImage(
        @PathVariable Long postId,
        @RequestParam("file") MultipartFile file,
        @AuthenticationPrincipal Jwt jwt
    ) {
        var requesterId = UUID.fromString(Objects.requireNonNull(jwt.getSubject()));
        postImageService.uploadImage(postId, requesterId, file);
    }

    @GetMapping
    @Operation(
        summary = "Get a post's image",
        description = "Streams the post's image. Public posts are accessible to everyone, "
            + "but private posts are only accessible to their author.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "The image"),
        @ApiResponse(
            responseCode = "404",
            description = "Post doesn't exist, or has no image",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public InputStreamResource getImage(
        @PathVariable Long postId,
        @AuthenticationPrincipal Jwt jwt,
        HttpServletResponse response
    ) {
        UUID userId = jwt != null ? UUID.fromString(jwt.getSubject()) : null;
        var storedFile = postImageService.downloadImage(postId, userId);

        response.setContentType(storedFile.contentType());
        response.setContentLengthLong(storedFile.size());
        response.setHeader(X_CONTENT_TYPE_OPTIONS_HEADER, NOSNIFF);

        return new InputStreamResource(storedFile.content());
    }
}
