package devops.cs.ut.ee.service;

import devops.cs.ut.ee.cursor.PostCursorCodec;
import devops.cs.ut.ee.dto.request.CreatePostRequest;
import devops.cs.ut.ee.dto.response.PostPageResponse;
import devops.cs.ut.ee.dto.response.PostResponse;
import devops.cs.ut.ee.entity.Post;
import devops.cs.ut.ee.exception.EntityNotFoundException;
import devops.cs.ut.ee.mappers.PostMapper;
import devops.cs.ut.ee.projection.PostVoteTotal;
import devops.cs.ut.ee.repository.PostRepository;
import devops.cs.ut.ee.repository.SubredditRepository;
import devops.cs.ut.ee.repository.VoteRepository;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.ScrollPosition;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PostService {

    private final PostRepository postRepository;
    private final SubredditRepository subredditRepository;
    private final VoteRepository voteRepository;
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

        // A post can't have votes before it exists, so this is always 0 right after creation.
        return postMapper.toResponse(saved, 0L);
    }

    @Transactional(readOnly = true)
    public PostResponse getPost(Long postId) {
        var post = postRepository.findById(postId)
            .orElseThrow(() -> new EntityNotFoundException(String.format("Post %s not found", postId)));

        return postMapper.toResponse(post, voteRepository.sumValueByPostId(postId));
    }

    @Transactional(readOnly = true)
    public PostPageResponse listPosts(String cursor, int limit) {
        var defaultValue = 0L;
        var position = cursor == null ? ScrollPosition.keyset() : PostCursorCodec.decode(cursor);
        var window = postRepository.findByOrderByCreatedAtDescIdDesc(Limit.of(limit), position);
        var postIds = window.getContent().stream().map(Post::getId).toList();

        Map<Long, Long> voteCounts = postIds.isEmpty()
            ? Map.of()
            : voteRepository.sumValuesByPostIds(postIds)
            .stream()
            .collect(Collectors.toMap(PostVoteTotal::getPostId, PostVoteTotal::getTotal));

        var posts = window.getContent().stream()
            .map(post -> postMapper.toResponse(post, voteCounts.getOrDefault(post.getId(), defaultValue)))
            .toList();

        var hasMore = window.hasNext();
        var nextCursor = hasMore ? PostCursorCodec.encode(window.positionAt(window.size() - 1)) : null;

        return postMapper.toPageResponse(posts, nextCursor, hasMore);
    }
}
