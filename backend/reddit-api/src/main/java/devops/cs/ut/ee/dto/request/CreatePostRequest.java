package devops.cs.ut.ee.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Payload for creating a new text post")
public record CreatePostRequest(
    @Schema(description = "Post title", example = "What's your favorite build tool?")
    @NotBlank
    @Size(max = 100)
    String title,

    @Schema(
        description = "Post body text; may be omitted or empty, but not whitespace-only",
        example = "Curious what people prefer these days."
    )
    @Pattern(regexp = "^(?:[\\s\\S]*\\S[\\s\\S]*)?$", message = "must not be whitespace-only")
    @Size(max = 20000)
    String body,

    @Schema(description = "Id of the subreddit this post is created in", example = "1")
    @NotNull
    Long subredditId,

    @Schema(description = "Optional display name", example = "user")
    @Size(max = 25)
    String authorName,

    @Schema(description = "Choice if the post is anonymous", example = "true")
    boolean anonymous
) {
}
