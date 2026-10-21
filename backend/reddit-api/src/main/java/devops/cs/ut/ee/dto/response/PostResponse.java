package devops.cs.ut.ee.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.Builder;

@Builder
@Schema(description = "A post, as returned by the API")
public record PostResponse(
    @Schema(description = "Post id", example = "1") Long id,
    @Schema(description = "Post title", example = "What's your favorite build tool?") String title,
    @Schema(description = "Post body text", example = "Curious what people prefer these days.")
    String body,
    @Schema(description = "Id of the user who authored this post") UUID authorId,
    @Schema(description = "Display name of the post author", example = "User") String authorName,
    @Schema(description = "Whether the current user owns this post") boolean isOwner,
    @Schema(description = "Name of the subreddit this post belongs to", example = "gradle")
    String subredditName,
    @Schema(description = "Net vote count (upvotes minus downvotes)", example = "0") long voteCount,
    @Schema(description = "Whether this post has an attached image") boolean hasImage,
    @Schema(description = "Whether this post is private") boolean isPrivate,
    @Schema(description = "When the post was created") LocalDateTime createdAt) {
}
