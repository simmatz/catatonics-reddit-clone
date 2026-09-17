package devops.cs.ut.ee.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import devops.cs.ut.ee.dto.request.CreatePostRequest;
import devops.cs.ut.ee.dto.response.PostResponse;
import devops.cs.ut.ee.entity.Post;
import devops.cs.ut.ee.entity.Subreddit;
import devops.cs.ut.ee.exception.EntityNotFoundException;
import devops.cs.ut.ee.mappers.PostMapper;
import devops.cs.ut.ee.repository.PostRepository;
import devops.cs.ut.ee.repository.SubredditRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PostServiceTest {

    @Mock
    private PostRepository postRepository;

    @Mock
    private SubredditRepository subredditRepository;

    @Mock
    private PostMapper postMapper;

    @InjectMocks
    private PostService postService;

    @Test
    void createPost_throwsEntityNotFoundException_whenSubredditDoesNotExist() {
        var request = new CreatePostRequest("Title", "Body", 1L);
        var authorId = UUID.randomUUID();

        when(subredditRepository.findById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> postService.createPost(request, authorId))
            .isInstanceOf(EntityNotFoundException.class)
            .hasMessage("Subreddit 1 not found");

        verify(postRepository, never()).save(any());
    }

    @Test
    void createPost_savesAndReturnsMappedResponse_whenSubredditExists() {
        var request = new CreatePostRequest("Title", "Body", 1L);
        var authorId = UUID.randomUUID();
        var subreddit = new Subreddit();
        var entityToSave = Post.builder().title("Title").body("Body").build();
        var savedEntity = Post.builder().title("Title").body("Body").build();
        var expectedResponse = PostResponse.builder().id(42L).title("Title").body("Body").build();

        subreddit.setId(1L);
        savedEntity.setId(42L);

        when(subredditRepository.findById(1L)).thenReturn(Optional.of(subreddit));
        when(postMapper.toEntity(request, subreddit, authorId)).thenReturn(entityToSave);
        when(postRepository.save(entityToSave)).thenReturn(savedEntity);
        when(postMapper.toResponse(savedEntity)).thenReturn(expectedResponse);

        var result = postService.createPost(request, authorId);

        assertThat(result).isEqualTo(expectedResponse);
    }
}
