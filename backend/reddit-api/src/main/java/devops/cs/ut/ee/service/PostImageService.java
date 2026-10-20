package devops.cs.ut.ee.service;

import devops.cs.ut.ee.dto.response.StoredFile;
import devops.cs.ut.ee.dto.websocket.PostEvent;
import devops.cs.ut.ee.exception.EntityNotFoundException;
import devops.cs.ut.ee.exception.ForbiddenException;
import devops.cs.ut.ee.mappers.PostImageMapper;
import devops.cs.ut.ee.repository.PostImageRepository;
import devops.cs.ut.ee.repository.PostRepository;
import devops.cs.ut.ee.util.PostImageValidator;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
public class PostImageService {

    private final PostRepository postRepository;
    private final PostImageRepository postImageRepository;
    private final PostImageMapper postImageMapper;
    private final FileStorageService fileStorageService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public void uploadImage(Long postId, UUID requesterId, MultipartFile file) {
        var post = postRepository.findById(postId)
            .orElseThrow(() -> new EntityNotFoundException(String.format("Post %s not found", postId)));

        if (!post.getAuthorId().equals(requesterId)) {
            throw new ForbiddenException("Only the post's author can attach an image to it");
        }

        var contentType = PostImageValidator.validateAndDetectContentType(file);
        var existingImage = postImageRepository.findByPostId(postId);
        var storageKey = UUID.randomUUID().toString();

        existingImage.ifPresent(image -> fileStorageService.delete(image.getStorageKey()));

        try (var data = file.getInputStream()) {
            fileStorageService.upload(storageKey, data, file.getSize(), contentType);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read uploaded file", e);
        }

        var postImage = existingImage.orElseGet(() -> postImageMapper.toEntity(
            post, storageKey, contentType, file.getSize(), file.getOriginalFilename()));

        if (existingImage.isPresent()) {
            postImageMapper.updateEntity(
                postImage, storageKey, contentType, file.getSize(), file.getOriginalFilename());
        }

        eventPublisher.publishEvent(PostEvent.imageUploaded(post.getId()));
        postImageRepository.save(postImage);
    }

    @Transactional(readOnly = true)
    public StoredFile downloadImage(Long postId, UUID authorId) {
        var post = postRepository.findById(postId)
            .orElseThrow(() -> new EntityNotFoundException(
                String.format("Post %s not found", postId)));

        if (post.isPrivate()
            && (authorId == null || !post.getAuthorId().equals(authorId))) {
            throw new EntityNotFoundException(
                String.format("Post %s not found", postId));
        }

        var postImage = postImageRepository.findByPostId(postId)
            .orElseThrow(() -> new EntityNotFoundException(String.format("Post %s has no image", postId)));

        return fileStorageService.download(postImage.getStorageKey());
    }
}
