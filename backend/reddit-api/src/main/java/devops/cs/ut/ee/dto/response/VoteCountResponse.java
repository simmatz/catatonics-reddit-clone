package devops.cs.ut.ee.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

@Builder
@Schema(description = "Net vote count for a post")
public record VoteCountResponse(
    @Schema(description = "Net vote count (upvotes minus downvotes)", example = "3") long count) {
}
