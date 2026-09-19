package devops.cs.ut.ee.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import lombok.Builder;

@Builder
@Schema(description = "A page of posts, cursor-paginated")
public record PostPageResponse(
    @Schema(description = "Posts in this page, newest first") List<PostResponse> posts,
    @Schema(description = "Opaque cursor to fetch the next page; null if there is no next page")
        String nextCursor,
    @Schema(description = "Whether there are more posts after this page") boolean hasMore) {
}
