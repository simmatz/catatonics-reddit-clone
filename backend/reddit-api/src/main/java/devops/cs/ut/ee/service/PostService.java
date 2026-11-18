package devops.cs.ut.ee.service;

import devops.cs.ut.ee.cursor.PostCursorCodec;
import devops.cs.ut.ee.dto.request.CreatePostRequest;
import devops.cs.ut.ee.dto.response.PostPageResponse;
import devops.cs.ut.ee.dto.response.PostResponse;
import devops.cs.ut.ee.dto.websocket.PostEvent;
import devops.cs.ut.ee.entity.Post;
import devops.cs.ut.ee.exception.EntityNotFoundException;
import devops.cs.ut.ee.exception.ForbiddenException;
import devops.cs.ut.ee.mappers.PostMapper;
import devops.cs.ut.ee.projection.PostVoteTotal;
import devops.cs.ut.ee.repository.PostImageRepository;
import devops.cs.ut.ee.repository.PostRepository;
import devops.cs.ut.ee.repository.SubredditRepository;
import devops.cs.ut.ee.repository.VoteRepository;
import io.opentelemetry.api.metrics.LongCounter;
import io.opentelemetry.api.metrics.Meter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.ScrollPosition;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PostService {

    private final PostRepository postRepository;
    private final SubredditRepository subredditRepository;
    private final VoteRepository voteRepository;
    private final PostImageRepository postImageRepository;
    private final PostMapper postMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final LongCounter postsCreatedCounter;

    public PostService(
        PostRepository postRepository,
        SubredditRepository subredditRepository,
        VoteRepository voteRepository,
        PostImageRepository postImageRepository,
        PostMapper postMapper,
        ApplicationEventPublisher eventPublisher,
        Meter meter
    ) {
        this.postRepository = postRepository;
        this.subredditRepository = subredditRepository;
        this.voteRepository = voteRepository;
        this.postImageRepository = postImageRepository;
        this.postMapper = postMapper;
        this.eventPublisher = eventPublisher;

        this.postsCreatedCounter = meter.counterBuilder("reddit.posts.created")
            .setDescription("Total number of posts created")
            .build();
    }

    private static String resolveAuthorName(String usernameFromToken) {
        if (usernameFromToken == null || usernameFromToken.isBlank()) {
            throw new IllegalStateException("JWT is missing the 'preferred_username' claim");
        }
        return usernameFromToken.trim();
    }

    @Transactional
    public PostResponse createPost(CreatePostRequest request, UUID authorId, String authorName) {
        var subreddit = subredditRepository
            .findById(request.subredditId())
            .orElseThrow(
                () ->
                    new EntityNotFoundException(
                        String.format("Subreddit %s not found", request.subredditId())));

        var displayName = resolveAuthorName(authorName);
        var saved = postRepository.save(postMapper.toEntity(request, subreddit, authorId, displayName));

        // A post can't have votes or an image before it exists, so both start at their
        // empty defaults; the image is attached via a separate follow-up call.
        eventPublisher.publishEvent(PostEvent.created(saved.getId()));
        postsCreatedCounter.add(1);
        return postMapper.toResponse(saved, 0L, false, authorId);
    }

    @Transactional(readOnly = true)
    public PostResponse getPost(Long postId, UUID authorId) {
        var post = postRepository.findById(postId)
            .orElseThrow(() -> new EntityNotFoundException(String.format("Post %s not found", postId)));

        if (post.isPrivate() && !post.getAuthorId().equals(authorId)) {
            throw new EntityNotFoundException(String.format("Post %s not found", postId));
        }

        var hasImage = postImageRepository.findByPostId(postId).isPresent();

        return postMapper.toResponse(post, voteRepository.sumValueByPostId(postId), hasImage, authorId);
    }

    @Transactional(readOnly = true)
    public PostPageResponse listPosts(String cursor, int limit, UUID currentUserId) {
        var defaultValue = 0L;
        var position = cursor == null ? ScrollPosition.keyset() : PostCursorCodec.decode(cursor);
        var window = postRepository.findByIsPrivateFalseOrderByCreatedAtDescIdDesc(Limit.of(limit), position);
        var postIds = window.getContent().stream().map(Post::getId).toList();

        Map<Long, Long> voteCounts = postIds.isEmpty()
            ? Map.of()
            : voteRepository.sumValuesByPostIds(postIds)
            .stream()
            .collect(Collectors.toMap(PostVoteTotal::getPostId, PostVoteTotal::getTotal));

        var postIdsWithImage = postIds.isEmpty()
            ? Set.of()
            : postImageRepository.findPostIdsWithImage(Set.copyOf(postIds));

        var posts = window.getContent()
            .stream()
            .map(post -> postMapper.toResponse(
                post,
                voteCounts.getOrDefault(post.getId(), defaultValue),
                postIdsWithImage.contains(post.getId()),
                currentUserId))
            .toList();

        var hasMore = window.hasNext();
        var nextCursor = hasMore ? PostCursorCodec.encode(window.positionAt(window.size() - 1)) : null;

        return postMapper.toPageResponse(posts, nextCursor, hasMore);
    }

    @Transactional
    public PostResponse makePostPrivate(Long postId, UUID authorId, boolean isPrivate) {
        var post = postRepository.findById(postId)
            .orElseThrow(() -> new EntityNotFoundException(
                String.format("Post %s not found", postId)));

        if (!post.getAuthorId().equals(authorId)) {
            throw new ForbiddenException("You can only change the visibility of your own posts.");
        }

        post.setPrivate(isPrivate);
        var saved = postRepository.save(post);
        var hasImage = postImageRepository.findByPostId(postId).isPresent();

        if (isPrivate) {
            eventPublisher.publishEvent(PostEvent.hidden(postId));
        } else {
            eventPublisher.publishEvent(PostEvent.published(postId));
        }

        return postMapper.toResponse(
            saved,
            voteRepository.sumValueByPostId(postId),
            hasImage,
            authorId
        );
    }

    @Transactional(readOnly = true)
    public List<PostResponse> getMyPosts(UUID authorId) {
        var posts = postRepository.findByAuthorIdOrderByCreatedAtDescIdDesc(authorId);

        return posts.stream()
            .map(post -> {
                var postId = post.getId();
                var hasImage = postImageRepository.findByPostId(postId).isPresent();

                return postMapper.toResponse(
                    post,
                    voteRepository.sumValueByPostId(postId),
                    hasImage,
                    authorId
                );
            })
            .toList();
    }
}
