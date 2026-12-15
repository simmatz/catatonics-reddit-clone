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
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VoteService {

    private static final short UPVOTE = 1;
    private static final short DOWNVOTE = -1;
    private static final AttributeKey<Long> POST_ID = AttributeKey.longKey("post.id");
    private static final AttributeKey<String> VOTE_DIRECTION = AttributeKey.stringKey("vote.direction");
    private static final AttributeKey<String> VOTE_RESULT = AttributeKey.stringKey("vote.result");

    private final PostRepository postRepository;
    private final VoteRepository voteRepository;
    private final VoteMapper voteMapper;
    private final LongCounter votesCounter;
    private final ApplicationEventPublisher eventPublisher;
    private final Tracer tracer;

    public VoteService(
        PostRepository postRepository,
        VoteRepository voteRepository,
        VoteMapper voteMapper,
        ApplicationEventPublisher applicationEventPublisher,
        Meter meter,
        Tracer tracer
    ) {
        this.postRepository = postRepository;
        this.voteRepository = voteRepository;
        this.voteMapper = voteMapper;
        this.votesCounter = meter.counterBuilder("reddit.votes.cast")
            .setDescription("Total number of votes cast")
            .build();
        this.eventPublisher = applicationEventPublisher;
        this.tracer = tracer;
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
        var direction = (value == UPVOTE) ? "up" : "down";
        var span = tracer.spanBuilder("cast-vote")
            .setAttribute(POST_ID, postId)
            .setAttribute(VOTE_DIRECTION, direction)
            .startSpan();

        try (Scope ignored = span.makeCurrent()) {
            if (!postRepository.existsById(postId)) {
                throw new EntityNotFoundException(String.format("Post %s not found", postId));
            }

            var existingVote = voteRepository.findByPostIdAndUserId(postId, userId);
            if (existingVote.isPresent()) {
                voteRepository.delete(existingVote.get());
                span.setAttribute(VOTE_RESULT, "removed");
            } else {
                voteRepository.upsertVote(postId, userId, value);
                votesCounter.add(1, Attributes.of(
                    AttributeKey.stringKey("direction"), direction
                ));
                span.setAttribute(VOTE_RESULT, "added");
            }

            var voteCountResponse = getVoteCount(postId);

            eventPublisher.publishEvent(PostEvent.voted(postId, voteCountResponse.count()));
            return voteCountResponse;
        } catch (RuntimeException e) {
            span.recordException(e);
            span.setStatus(StatusCode.ERROR, e.getMessage());
            throw e;
        } finally {
            span.end();
        }
    }
}
