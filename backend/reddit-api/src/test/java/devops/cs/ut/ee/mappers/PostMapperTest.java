package devops.cs.ut.ee.mappers;

import static org.assertj.core.api.Assertions.assertThat;

import devops.cs.ut.ee.dto.request.CreatePostRequest;
import devops.cs.ut.ee.entity.Post;
import devops.cs.ut.ee.entity.Subreddit;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PostMapperTest {

    private final PostMapper postMapper = new PostMapper();

    @Test
    void toEntity_mapsAllFieldsFromRequestAndArgs() {
        var subreddit = new Subreddit();
        subreddit.setId(1L);
        subreddit.setName("gradle");
        var authorId = UUID.randomUUID();
        var request = new CreatePostRequest("Title", "Body", 1L, false);

        var post = postMapper.toEntity(request, subreddit, authorId, "user");

        assertThat(post.getTitle()).isEqualTo("Title");
        assertThat(post.getBody()).isEqualTo("Body");
        assertThat(post.getSubreddit()).isSameAs(subreddit);
        assertThat(post.getAuthorId()).isEqualTo(authorId);
        assertThat(post.getAuthorName()).isEqualTo("user");
    }

    @Test
    void toResponse_mapsPostAndPassesThroughVoteCount() {
        var subreddit = new Subreddit();
        subreddit.setName("gradle");
        var authorId = UUID.randomUUID();
        var createdAt = LocalDateTime.now();
        var post =
            Post.builder()
                .title("Title")
                .body("Body")
                .subreddit(subreddit)
                .authorId(authorId)
                .authorName("user")
                .build();
        post.setId(42L);
        post.setCreatedAt(createdAt);

        var response = postMapper.toResponse(post, 7L, true, post.getAuthorId());

        assertThat(response.id()).isEqualTo(42L);
        assertThat(response.title()).isEqualTo("Title");
        assertThat(response.body()).isEqualTo("Body");
        assertThat(response.authorId()).isEqualTo(authorId);
        assertThat(response.authorName()).isEqualTo("user");
        assertThat(response.isOwner()).isTrue();
        assertThat(response.subredditName()).isEqualTo("gradle");
        assertThat(response.voteCount()).isEqualTo(7L);
        assertThat(response.hasImage()).isTrue();
        assertThat(response.createdAt()).isEqualTo(createdAt);
    }

    @Test
    void toEntity_treatsMissingAnonymousAsFalse() {
        var request = new CreatePostRequest("Title", "Body", 1L, null);

        var post = postMapper.toEntity(request, new Subreddit(), UUID.randomUUID(), "user");

        assertThat(post.getAnonymous()).isFalse();
    }

    @Test
    void toEntity_keepsNameWhenSliderIsSet() {
        var subreddit = new Subreddit();
        var authorId = UUID.randomUUID();
        var request = new CreatePostRequest("Title", "Body", 1L, true);

        var post = postMapper.toEntity(request, subreddit, authorId, "user");

        assertThat(post.getAuthorName()).isEqualTo("user");
    }

    @Test
    void toResponse_anonymousPostHidesAuthorButRecognizesOwner() {
        var authorId = UUID.randomUUID();
        var subreddit = new Subreddit();
        subreddit.setName("test");

        var post = Post.builder()
            .authorId(authorId)
            .authorName("user")
            .anonymous(true)
            .subreddit(subreddit)
            .build();

        var response = postMapper.toResponse(post, 0L, false, authorId);

        assertThat(response.authorId()).isNull();
        assertThat(response.authorName()).isEqualTo("anonymous");
        assertThat(response.isOwner()).isTrue();
    }
}
