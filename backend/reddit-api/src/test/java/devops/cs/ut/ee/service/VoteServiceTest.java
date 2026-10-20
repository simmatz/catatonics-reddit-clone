package devops.cs.ut.ee.service;

import static io.opentelemetry.api.OpenTelemetry.noop;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import devops.cs.ut.ee.entity.Post;
import devops.cs.ut.ee.entity.Vote;
import devops.cs.ut.ee.exception.EntityNotFoundException;
import devops.cs.ut.ee.mappers.VoteMapper;
import devops.cs.ut.ee.repository.PostRepository;
import devops.cs.ut.ee.repository.VoteRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class VoteServiceTest {

    @Mock
    private PostRepository postRepository;

    @Mock
    private VoteRepository voteRepository;

    private VoteService voteService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @BeforeEach
    void setUp() {
        voteService = new VoteService(
            postRepository,
            voteRepository,
            new VoteMapper(),
            eventPublisher,
            noop().getMeter("test")
        );
    }

    @Test
    void upvoteCreatesNewVote() {
        Long postId = 1L;
        UUID userId = UUID.randomUUID();

        when(postRepository.existsById(postId))
            .thenReturn(true);

        when(voteRepository.sumValueByPostId(postId))
            .thenReturn(1L);

        var response = voteService.upvote(postId, userId);

        verify(voteRepository).upsertVote(postId, userId, (short) 1);
        assertEquals(1L, response.count());
    }

    @Test
    void getVoteCountReturnsNetVoteCount() {
        Long postId = 1L;

        when(voteRepository.sumValueByPostId(postId))
            .thenReturn(3L);

        var response = voteService.getVoteCount(postId);

        assertEquals(3L, response.count());
    }

    @Test
    void upvoteNonexistentPostThrowsException() {
        Long postId = 999L;
        UUID userId = UUID.randomUUID();

        when(postRepository.existsById(postId))
            .thenReturn(false);

        assertThrows(
            EntityNotFoundException.class,
            () -> voteService.upvote(postId, userId)
        );
        verify(voteRepository, never())
            .upsertVote(postId, userId, (short) 1);
    }

    @Test
    void upvoteWhenAlreadyUpvotedRemovesTheVote() {
        Long postId = 1L;
        UUID userId = UUID.randomUUID();
        Post post = Post.builder().build();
        Vote existingVote = Vote.builder().post(post).userId(userId).value((short) 1).build();

        when(postRepository.existsById(postId))
            .thenReturn(true);

        when(voteRepository.findByPostIdAndUserId(postId, userId))
            .thenReturn(Optional.of(existingVote));

        when(voteRepository.sumValueByPostId(postId))
            .thenReturn(0L);

        var response = voteService.upvote(postId, userId);

        verify(voteRepository).delete(existingVote);
        verify(voteRepository, never()).upsertVote(any(), any(), anyShort());
        assertEquals(0L, response.count());
    }

    @Test
    void downvoteWhenAlreadyUpvotedRemovesTheVoteInsteadOfSwitching() {
        Long postId = 1L;
        UUID userId = UUID.randomUUID();
        Post post = Post.builder().build();
        Vote existingVote = Vote.builder().post(post).userId(userId).value((short) 1).build();

        when(postRepository.existsById(postId))
            .thenReturn(true);

        when(voteRepository.findByPostIdAndUserId(postId, userId))
            .thenReturn(Optional.of(existingVote));

        when(voteRepository.sumValueByPostId(postId))
            .thenReturn(0L);

        var response = voteService.downvote(postId, userId);

        verify(voteRepository).delete(existingVote);
        verify(voteRepository, never()).upsertVote(any(), any(), anyShort());
        assertEquals(0L, response.count());
    }
}
