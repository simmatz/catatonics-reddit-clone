package devops.cs.ut.ee.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Payload for creating a new text post")
public record CreatePostRequest(
    @Schema(description = "Post title", example = "What's your favorite build tool?")
        @NotBlank
        @Size(max = 300)
        String title,
    @Schema(description = "Post body text", example = "Curious what people prefer these days.")
        @NotBlank
        @Size(max = 20000)
        String body,
    @Schema(description = "Id of the subreddit this post is created in", example = "1")
        @NotNull
        Long subredditId) {
}
