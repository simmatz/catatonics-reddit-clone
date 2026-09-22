package devops.cs.ut.ee.service;

import devops.cs.ut.ee.dto.response.VoteCountResponse;
import devops.cs.ut.ee.exception.EntityNotFoundException;
import devops.cs.ut.ee.mappers.VoteMapper;
import devops.cs.ut.ee.repository.PostRepository;
import devops.cs.ut.ee.repository.VoteRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class VoteService {

    private static final short UPVOTE = 1;
    private static final short DOWNVOTE = -1;

    private final PostRepository postRepository;
    private final VoteRepository voteRepository;
    private final VoteMapper voteMapper;

    @Transactional
    public VoteCountResponse upvote(Long postId, UUID userId) {
        return castVote(postId, userId, UPVOTE);
    }

    @Transactional
    public VoteCountResponse downvote(Long postId, UUID userId) {
        return castVote(postId, userId, DOWNVOTE);
    }

    public VoteCountResponse getVoteCount(Long postId) {
        return voteMapper.toCountResponse(voteRepository.sumValueByPostId(postId));
    }

    private VoteCountResponse castVote(Long postId, UUID userId, short value) {
        if (!postRepository.existsById(postId)) {
            throw new EntityNotFoundException(String.format("Post %s not found", postId));
        }

        var existingVote = voteRepository.findByPostIdAndUserId(postId, userId);
        if (existingVote.isPresent() && existingVote.get().getValue() == value) {
            voteRepository.delete(existingVote.get());
        } else {
            voteRepository.upsertVote(postId, userId, value);
        }
        return voteMapper.toCountResponse(voteRepository.sumValueByPostId(postId));
    }
}
