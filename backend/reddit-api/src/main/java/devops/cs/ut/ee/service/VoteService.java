package devops.cs.ut.ee.service;

import devops.cs.ut.ee.dto.response.VoteCountResponse;
import devops.cs.ut.ee.dto.websocket.PostEvent;
import devops.cs.ut.ee.exception.EntityNotFoundException;
import devops.cs.ut.ee.mappers.VoteMapper;
import devops.cs.ut.ee.repository.PostRepository;
import devops.cs.ut.ee.repository.VoteRepository;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.metrics.LongCounter;
import io.opentelemetry.api.metrics.Meter;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VoteService {

    private static final short UPVOTE = 1;
    private static final short DOWNVOTE = -1;

    private final PostRepository postRepository;
    private final VoteRepository voteRepository;
    private final VoteMapper voteMapper;
    private final LongCounter votesCounter;
    private final ApplicationEventPublisher eventPublisher;

    public VoteService(PostRepository postRepository,
                       VoteRepository voteRepository,
                       VoteMapper voteMapper,
                       ApplicationEventPublisher applicationEventPublisher,
                       Meter meter) {
        this.postRepository = postRepository;
        this.voteRepository = voteRepository;
        this.voteMapper = voteMapper;
        this.votesCounter = meter.counterBuilder("reddit.votes.cast")
            .setDescription("Total number of votes cast")
            .build();
        this.eventPublisher = applicationEventPublisher;
    }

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
        String direction = (value == UPVOTE) ? "up" : "down";
        if (existingVote.isPresent()) {
            voteRepository.delete(existingVote.get());
        } else {
            voteRepository.upsertVote(postId, userId, value);
            votesCounter.add(1, Attributes.of(
                AttributeKey.stringKey("direction"), direction
            ));
        }

        var voteCountResponse = getVoteCount(postId);

        eventPublisher.publishEvent(PostEvent.voted(postId, voteCountResponse.count()));
        return voteCountResponse;
    }
}
