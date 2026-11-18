package devops.cs.ut.ee.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import devops.cs.ut.ee.dto.request.CreatePostRequest;
import devops.cs.ut.ee.dto.response.PostResponse;
import devops.cs.ut.ee.entity.Post;
import devops.cs.ut.ee.entity.Subreddit;
import devops.cs.ut.ee.exception.EntityNotFoundException;
import devops.cs.ut.ee.exception.ForbiddenException;
import devops.cs.ut.ee.mappers.PostMapper;
import devops.cs.ut.ee.projection.PostVoteTotal;
import devops.cs.ut.ee.repository.PostImageRepository;
import devops.cs.ut.ee.repository.PostRepository;
import devops.cs.ut.ee.repository.SubredditRepository;
import devops.cs.ut.ee.repository.VoteRepository;
import io.opentelemetry.api.metrics.LongCounter;
import io.opentelemetry.api.metrics.LongCounterBuilder;
import io.opentelemetry.api.metrics.Meter;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.ScrollPosition;
import org.springframework.data.domain.Window;

@ExtendWith(MockitoExtension.class)
class PostServiceTest {

    @Mock
    private PostRepository postRepository;

    @Mock
    private SubredditRepository subredditRepository;

    @Mock
    private VoteRepository voteRepository;

    @Mock
    private PostImageRepository postImageRepository;

    @Spy
    private PostMapper postMapper;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private Meter meter;

    @Mock
    private LongCounterBuilder counterBuilder;

    @Mock
    private LongCounter postsCreatedCounter;

    @BeforeEach
    void setUp() {
        when(meter.counterBuilder("reddit.posts.created"))
            .thenReturn(counterBuilder);
        when(counterBuilder.setDescription(any()))
            .thenReturn(counterBuilder);
        when(counterBuilder.build())
            .thenReturn(postsCreatedCounter);

        postService = new PostService(
            postRepository,
            subredditRepository,
            voteRepository,
            postImageRepository,
            postMapper,
            eventPublisher,
            meter
        );
    }

    private PostService postService;

    @Test
    void createPost_throwsEntityNotFoundException_whenSubredditDoesNotExist() {
        var request = new CreatePostRequest("Title", "Body", 1L, false);
        var authorId = UUID.randomUUID();

        when(subredditRepository.findById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> postService.createPost(request, authorId, "user"))
            .isInstanceOf(EntityNotFoundException.class)
            .hasMessage("Subreddit 1 not found");

        verify(postRepository, never()).save(any());
    }

    @Test
    void createPost_savesAndReturnsMappedResponse_whenSubredditExists() {
        var subreddit = new Subreddit();
        var authorId = UUID.randomUUID();
        var request = new CreatePostRequest("Title", "Body", 1L, false);
        var entityToSave = Post.builder().title("Title").body("Body").build();
        var savedEntity = Post.builder().title("Title").body("Body").build();
        var expectedResponse = PostResponse.builder().id(42L).title("Title").body("Body").build();

        subreddit.setId(1L);
        subreddit.setName("test");

        savedEntity.setId(42L);
        savedEntity.setSubreddit(subreddit);

        when(subredditRepository.findById(1L)).thenReturn(Optional.of(subreddit));
        when(postMapper.toEntity(request, subreddit, authorId, "user")).thenReturn(entityToSave);
        when(postRepository.save(entityToSave)).thenReturn(savedEntity);
        when(postMapper.toResponse(savedEntity, 0L, false, authorId)).thenReturn(expectedResponse);

        var result = postService.createPost(request, authorId, "user");

        assertThat(result).isEqualTo(expectedResponse);
        verify(postsCreatedCounter).add(1);
    }

    @Test
    void getPost_returnsMappedResponse_whenExists() {
        var subreddit = new Subreddit();
        var post = Post.builder().title("Title").body("Body").build();
        var expectedResponse = PostResponse.builder()
            .id(1L)
            .voteCount(5L)
            .build();

        subreddit.setId(1L);
        subreddit.setName("test");
        post.setId(1L);
        post.setSubreddit(subreddit);

        when(postRepository.findById(1L)).thenReturn(Optional.of(post));
        when(voteRepository.sumValueByPostId(1L)).thenReturn(5L);
        when(postImageRepository.findByPostId(1L)).thenReturn(Optional.empty());
        when(postMapper.toResponse(post, 5L, false, null)).thenReturn(expectedResponse);

        var result = postService.getPost(1L, null);

        assertThat(result.voteCount()).isEqualTo(5L);
        verify(voteRepository).sumValueByPostId(1L);
    }

    @Test
    void getPost_throwsEntityNotFoundException_whenMissing() {
        when(postRepository.findById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> postService.getPost(1L, null))
            .isInstanceOf(EntityNotFoundException.class)
            .hasMessage("Post 1 not found");
    }

    @Test
    void listPosts_returnsMappedPageWithNextCursor_whenThereAreMorePosts() {
        var subreddit = new Subreddit();
        var post = Post.builder().title("Title").body("Body").build();
        var expectedResponse = PostResponse.builder().id(1L).build();

        subreddit.setId(1L);
        subreddit.setName("test");

        post.setId(1L);
        post.setSubreddit(subreddit);
        post.setCreatedAt(LocalDateTime.now());

        var window = Window.from(
            List.of(post),
            idx -> ScrollPosition.forward(Map.of("createdAt", post.getCreatedAt(), "id", post.getId())), true
        );

        when(postRepository.findByIsPrivateFalseOrderByCreatedAtDescIdDesc(any(), any())).thenReturn(window);
        when(voteRepository.sumValuesByPostIds(List.of(1L))).thenReturn(List.of());
        when(postImageRepository.findPostIdsWithImage(Set.of(1L))).thenReturn(Set.of());
        when(postMapper.toResponse(post, 0L, false, null)).thenReturn(expectedResponse);

        var result = postService.listPosts(null, 20, null);

        assertThat(result.posts()).containsExactly(expectedResponse);
        assertThat(result.hasMore()).isTrue();
        assertThat(result.nextCursor()).isNotNull();
    }

    @Test
    void listPosts_returnsNullCursorAndEmptyList_whenNoPostsLeft() {
        Window<Post> window = Window.from(List.of(), idx -> ScrollPosition.keyset(), false);

        when(postRepository.findByIsPrivateFalseOrderByCreatedAtDescIdDesc(any(), any())).thenReturn(window);

        var result = postService.listPosts(null, 20, null);

        assertThat(result.posts()).isEmpty();
        assertThat(result.hasMore()).isFalse();
        assertThat(result.nextCursor()).isNull();
    }

    @Test
    void listPosts_returnsCorrectVoteCounts() {
        var subreddit = new Subreddit();
        subreddit.setName("test");

        var firstPost = Post.builder()
            .title("First post")
            .subreddit(subreddit)
            .build();
        firstPost.setId(1L);

        var secondPost = Post.builder()
            .title("Second post")
            .subreddit(subreddit)
            .build();
        secondPost.setId(2L);

        var window = Window.from(
            List.of(firstPost, secondPost),
            idx -> ScrollPosition.keyset(),
            false
        );

        PostVoteTotal firstPostVotes = new PostVoteTotal() {
            @Override
            public Long getPostId() {
                return 1L;
            }

            @Override
            public Long getTotal() {
                return 5L;
            }
        };

        when(postRepository.findByIsPrivateFalseOrderByCreatedAtDescIdDesc(any(), any()))
            .thenReturn(window);

        when(voteRepository.sumValuesByPostIds(List.of(1L, 2L)))
            .thenReturn(List.of(firstPostVotes));

        var result = postService.listPosts(null, 20, null);

        assertThat(result.posts()).hasSize(2);
        assertThat(result.posts().get(0).voteCount()).isEqualTo(5L);
        assertThat(result.posts().get(1).voteCount()).isZero();
    }

    @Test
    void makePostPrivate_setsPostPrivate_whenUserIsAuthor() {
        var authorId = UUID.randomUUID();
        var post = Post.builder()
            .authorId(authorId)
            .build();
        post.setId(1L);

        var expectedResponse = PostResponse.builder().id(1L).build();

        when(postRepository.findById(1L)).thenReturn(Optional.of(post));
        when(postRepository.save(post)).thenReturn(post);
        when(postImageRepository.findByPostId(1L)).thenReturn(Optional.empty());

        doReturn(expectedResponse)
            .when(postMapper).toResponse(post, 0L, false, authorId);

        postService.makePostPrivate(1L, authorId, true);

        assertThat(post.isPrivate()).isTrue();
        verify(postRepository).save(post);
    }

    @Test
    void makePostPrivate_setsPostPublic_whenUserIsAuthor() {
        var authorId = UUID.randomUUID();
        var post = Post.builder()
            .authorId(authorId)
            .build();
        post.setId(1L);
        post.setPrivate(true);

        var expectedResponse = PostResponse.builder().id(1L).build();

        when(postRepository.findById(1L)).thenReturn(Optional.of(post));
        when(postRepository.save(post)).thenReturn(post);
        when(postImageRepository.findByPostId(1L)).thenReturn(Optional.empty());

        doReturn(expectedResponse)
            .when(postMapper).toResponse(post, 0L, false, authorId);

        postService.makePostPrivate(1L, authorId, false);

        assertThat(post.isPrivate()).isFalse();
        verify(postRepository).save(post);
    }

    @Test
    void makePostPrivate_throwsAccessDenied_whenUserIsNotAuthor() {
        var post = Post.builder()
            .authorId(UUID.randomUUID())
            .build();
        post.setId(1L);

        var otherUserId = UUID.randomUUID();

        when(postRepository.findById(1L)).thenReturn(Optional.of(post));

        assertThatThrownBy(() -> postService.makePostPrivate(1L, otherUserId, true))
            .isInstanceOf(ForbiddenException.class);

        verify(postRepository, never()).save(any());
    }

    @Test
    void makePostPrivate_throwsEntityNotFoundException_whenPostDoesNotExist() {
        var authorId = UUID.randomUUID();

        when(postRepository.findById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> postService.makePostPrivate(1L, authorId, true))
            .isInstanceOf(EntityNotFoundException.class)
            .hasMessage("Post 1 not found");

        verify(postRepository, never()).save(any());
    }
}
