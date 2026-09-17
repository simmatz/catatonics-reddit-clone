package devops.cs.ut.ee.controller;

import devops.cs.ut.ee.entity.Post;
import devops.cs.ut.ee.entity.Vote;
import devops.cs.ut.ee.repository.PostRepository;
import devops.cs.ut.ee.repository.VoteRepository;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@RestController
public class VoteController {
    private final VoteRepository voteRepository;
    private final PostRepository postRepository;

    public VoteController(VoteRepository voteRepository, PostRepository postRepository) {
        this.voteRepository = voteRepository;
        this.postRepository = postRepository;
    }

    @PostMapping("/{postId}/upvote")
    public void upvotePost(@AuthenticationPrincipal Jwt jwt, @PathVariable Long postId) {
        UUID userId = UUID.fromString(Objects.requireNonNull(jwt.getSubject()));

        Post post = postRepository.findById(postId).orElseThrow();

        Optional<Vote> existingVote = voteRepository.findByPostIdAndUserId(postId, userId);

        if (existingVote.isPresent()) {
            existingVote.get().setValue((short) 1);
            voteRepository.save(existingVote.get());
        } else {
            Vote vote = new Vote();
            vote.setPost(post);
            vote.setUserId(userId);
            vote.setValue((short) 1);
            voteRepository.save(vote);
        }
    }

    @PostMapping("/{postId}/downvote")
    public void downvotePost(@AuthenticationPrincipal Jwt jwt, @PathVariable Long postId) {
        UUID userId = UUID.fromString(Objects.requireNonNull(jwt.getSubject()));

        Post post = postRepository.findById(postId).orElseThrow();

        Optional<Vote> existingVote = voteRepository.findByPostIdAndUserId(postId, userId);

        if (existingVote.isPresent()) {
            existingVote.get().setValue((short) -1);
            voteRepository.save(existingVote.get());
        } else {
            Vote vote = new Vote();
            vote.setPost(post);
            vote.setUserId(userId);
            vote.setValue((short) -1);
            voteRepository.save(vote);
        }
    }

    @GetMapping("/{postId}/count")
    public Long getVoteCount(@PathVariable Long postId) {
        return voteRepository.sumValueByPostId(postId);
    }
}
