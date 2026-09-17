package devops.cs.ut.ee.service;

import devops.cs.ut.ee.dto.request.CreatePostRequest;
import devops.cs.ut.ee.dto.response.PostResponse;
import devops.cs.ut.ee.exception.EntityNotFoundException;
import devops.cs.ut.ee.mappers.PostMapper;
import devops.cs.ut.ee.repository.PostRepository;
import devops.cs.ut.ee.repository.SubredditRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PostService {

    private final PostRepository postRepository;
    private final SubredditRepository subredditRepository;
    private final PostMapper postMapper;

    @Transactional
    public PostResponse createPost(CreatePostRequest request, UUID authorId) {
        var subreddit = subredditRepository
            .findById(request.subredditId())
            .orElseThrow(
                () ->
                    new EntityNotFoundException(
                        String.format("Subreddit %s not found", request.subredditId())));

        var saved = postRepository.save(postMapper.toEntity(request, subreddit, authorId));

        return postMapper.toResponse(saved);
    }
}
