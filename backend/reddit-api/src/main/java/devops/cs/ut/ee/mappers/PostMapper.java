package devops.cs.ut.ee.mappers;

import devops.cs.ut.ee.dto.request.CreatePostRequest;
import devops.cs.ut.ee.dto.response.PostResponse;
import devops.cs.ut.ee.entity.Post;
import devops.cs.ut.ee.entity.Subreddit;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class PostMapper {

    public Post toEntity(CreatePostRequest request, Subreddit subreddit, UUID authorId) {
        return Post.builder()
            .subreddit(subreddit)
            .authorId(authorId)
            .title(request.title())
            .body(request.body())
            .build();
    }

    // voteCount is hardcoded to 0 - only used for freshly created posts so far. Revisit once
    // there's a read path that needs the real vote sum.
    public PostResponse toResponse(Post post) {
        return PostResponse.builder()
            .id(post.getId())
            .title(post.getTitle())
            .body(post.getBody())
            .authorId(post.getAuthorId())
            .subredditName(post.getSubreddit().getName())
            .voteCount(0L)
            .createdAt(post.getCreatedAt())
            .build();
    }
}
