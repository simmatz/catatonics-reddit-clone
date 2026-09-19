package devops.cs.ut.ee.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import devops.cs.ut.ee.entity.Post;
import devops.cs.ut.ee.entity.Vote;
import devops.cs.ut.ee.mappers.VoteMapper;
import devops.cs.ut.ee.repository.PostRepository;
import devops.cs.ut.ee.repository.VoteRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class VoteServiceTest {

    @Mock
    private PostRepository postRepository;

    @Mock
    private VoteRepository voteRepository;

    private VoteService voteService;

    @BeforeEach
    void setUp() {
        voteService = new VoteService(
            postRepository,
            voteRepository,
            new VoteMapper()
        );
    }

    @Test
    void upvoteCreatesNewVote() {
        Long postId = 1L;
        UUID userId = UUID.randomUUID();
        Post post = Post.builder().build();

        when(postRepository.findById(postId))
            .thenReturn(Optional.of(post));

        when(voteRepository.findByPostIdAndUserId(postId, userId))
            .thenReturn(Optional.empty());

        when(voteRepository.sumValueByPostId(postId))
            .thenReturn(1L);

        var response = voteService.upvote(postId, userId);

        ArgumentCaptor<Vote> voteCaptor =
            ArgumentCaptor.forClass(Vote.class);

        verify(voteRepository).save(voteCaptor.capture());

        Vote savedVote = voteCaptor.getValue();

        assertSame(post, savedVote.getPost());
        assertEquals(userId, savedVote.getUserId());
        assertEquals((short) 1, savedVote.getValue());
        assertEquals(1L, response.count());
    }

    @Test
    void downvoteChangesExistingVote() {
        Long postId = 1L;
        UUID userId = UUID.randomUUID();
        Post post = Post.builder().build();

        Vote existingVote = Vote.builder()
            .post(post)
            .userId(userId)
            .value((short) 1)
            .build();

        when(postRepository.findById(postId))
            .thenReturn(Optional.of(post));

        when(voteRepository.findByPostIdAndUserId(postId, userId))
            .thenReturn(Optional.of(existingVote));

        when(voteRepository.sumValueByPostId(postId))
            .thenReturn(-1L);

        var response = voteService.downvote(postId, userId);

        verify(voteRepository).save(existingVote);

        assertEquals((short) -1, existingVote.getValue());
        assertEquals(-1L, response.count());
    }

    @Test
    void getVoteCountReturnsNetVoteCount() {
        Long postId = 1L;

        when(voteRepository.sumValueByPostId(postId))
            .thenReturn(3L);

        var response = voteService.getVoteCount(postId);

        assertEquals(3L, response.count());
    }
}
