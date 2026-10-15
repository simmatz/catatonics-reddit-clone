package devops.cs.ut.ee.mappers;

import devops.cs.ut.ee.dto.request.CreatePostRequest;
import devops.cs.ut.ee.dto.response.PostPageResponse;
import devops.cs.ut.ee.dto.response.PostResponse;
import devops.cs.ut.ee.entity.Post;
import devops.cs.ut.ee.entity.Subreddit;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class PostMapper {

    public Post toEntity(CreatePostRequest request, Subreddit subreddit, UUID authorId) {
        String authorName = request.authorName();
        if (authorName == null || authorName.isBlank()) {
            authorName = "anonymous";
        } else {
            authorName = authorName.trim();
        }
        return Post.builder()
            .subreddit(subreddit)
            .authorId(authorId)
            .authorName(authorName)
            .anonymous(request.anonymous())
            .title(request.title())
            .body(request.body())
            .build();
    }

    public PostResponse toResponse(Post post, long voteCount, boolean hasImage) {
        String authorName = post.getAuthorName();
        UUID authorId = post.getAuthorId();
        if (post.isAnonymous()) {
            authorName = "anonymous";
            authorId = null;
        }

        return PostResponse.builder()
            .id(post.getId())
            .title(post.getTitle())
            .body(post.getBody())
            .authorId(authorId)
            .authorName(authorName)
            .subredditName(post.getSubreddit().getName())
            .voteCount(voteCount)
            .hasImage(hasImage)
            .createdAt(post.getCreatedAt())
            .build();
    }

    public PostPageResponse toPageResponse(
        List<PostResponse> posts,
        String nextCursor,
        boolean hasMore
    ) {
        return PostPageResponse.builder()
            .posts(posts)
            .nextCursor(nextCursor)
            .hasMore(hasMore)
            .build();
    }
}
