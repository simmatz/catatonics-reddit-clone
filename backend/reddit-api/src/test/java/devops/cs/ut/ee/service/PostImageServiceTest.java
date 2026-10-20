package devops.cs.ut.ee.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import devops.cs.ut.ee.dto.response.StoredFile;
import devops.cs.ut.ee.entity.Post;
import devops.cs.ut.ee.entity.PostImage;
import devops.cs.ut.ee.exception.EntityNotFoundException;
import devops.cs.ut.ee.exception.ForbiddenException;
import devops.cs.ut.ee.exception.InvalidFileException;
import devops.cs.ut.ee.mappers.PostImageMapper;
import devops.cs.ut.ee.repository.PostImageRepository;
import devops.cs.ut.ee.repository.PostRepository;
import java.io.ByteArrayInputStream;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

@ExtendWith(MockitoExtension.class)
class PostImageServiceTest {

    private static final byte[] JPEG_BYTES = {
        (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00, 0x01, 0x02,
    };

    @Mock
    private PostRepository postRepository;

    @Mock
    private PostImageRepository postImageRepository;

    @Mock
    private FileStorageService fileStorageService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Spy
    private PostImageMapper postImageMapper;

    @InjectMocks
    private PostImageService postImageService;

    @Test
    void uploadImage_throwsEntityNotFoundException_whenPostDoesNotExist() {
        var authorId = UUID.randomUUID();
        var file = new MockMultipartFile("file", "cat.jpg", "image/jpeg", JPEG_BYTES);

        when(postRepository.findById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> postImageService.uploadImage(1L, authorId, file))
            .isInstanceOf(EntityNotFoundException.class);

        verify(fileStorageService, never()).upload(anyString(), any(), anyLong(), anyString());
    }

    @Test
    void uploadImage_throwsForbiddenException_whenRequesterIsNotTheAuthor() {
        var authorId = UUID.randomUUID();
        var otherUserId = UUID.randomUUID();
        var post = Post.builder().authorId(authorId).build();
        var file = new MockMultipartFile("file", "cat.jpg", "image/jpeg", JPEG_BYTES);

        when(postRepository.findById(1L)).thenReturn(Optional.of(post));

        assertThatThrownBy(() -> postImageService.uploadImage(1L, otherUserId, file))
            .isInstanceOf(ForbiddenException.class);

        verify(fileStorageService, never()).upload(anyString(), any(), anyLong(), anyString());
    }

    @Test
    void uploadImage_throwsInvalidFileException_andNeverTouchesStorage_whenFileFailsValidation() {
        var authorId = UUID.randomUUID();
        var post = Post.builder().authorId(authorId).build();
        var file = new MockMultipartFile("file", "cat.jpg", "image/jpeg", new byte[0]);

        when(postRepository.findById(1L)).thenReturn(Optional.of(post));

        assertThatThrownBy(() -> postImageService.uploadImage(1L, authorId, file))
            .isInstanceOf(InvalidFileException.class);

        verify(fileStorageService, never()).upload(anyString(), any(), anyLong(), anyString());
        verify(postImageRepository, never()).save(any());
    }

    @Test
    void uploadImage_ignoresClientSuppliedContentType_andSavesNewPostImage_whenNoneExists() {
        var authorId = UUID.randomUUID();
        var post = Post.builder().authorId(authorId).build();
        // Client claims text/plain, but the bytes are a real JPEG signature.
        var file = new MockMultipartFile("file", "cat.txt", "text/plain", JPEG_BYTES);

        when(postRepository.findById(1L)).thenReturn(Optional.of(post));
        when(postImageRepository.findByPostId(1L)).thenReturn(Optional.empty());

        postImageService.uploadImage(1L, authorId, file);

        verify(fileStorageService).upload(
            anyString(), any(), eq((long) JPEG_BYTES.length), eq(MediaType.IMAGE_JPEG_VALUE));
        verify(postImageMapper).toEntity(eq(post), anyString(), eq(MediaType.IMAGE_JPEG_VALUE),
            eq((long) JPEG_BYTES.length), eq("cat.txt"));
        verify(postImageRepository).save(any(PostImage.class));
    }

    @Test
    void uploadImage_deletesOldObjectAndReplacesRow_whenImageAlreadyExists() {
        var authorId = UUID.randomUUID();
        var post = Post.builder().authorId(authorId).build();
        var file = new MockMultipartFile("file", "cat.jpg", "image/jpeg", JPEG_BYTES);
        var existingImage = PostImage.builder().post(post).storageKey("old-key").build();

        when(postRepository.findById(1L)).thenReturn(Optional.of(post));
        when(postImageRepository.findByPostId(1L)).thenReturn(Optional.of(existingImage));

        postImageService.uploadImage(1L, authorId, file);

        verify(fileStorageService).delete("old-key");
        verify(postImageMapper).updateEntity(eq(existingImage), anyString(), eq(MediaType.IMAGE_JPEG_VALUE),
            eq((long) JPEG_BYTES.length), eq("cat.jpg"));
        verify(postImageRepository).save(existingImage);
        assertThat(existingImage.getStorageKey()).isNotEqualTo("old-key");
    }

    @Test
    void downloadImage_returnsStoredFile_whenImageExists() {
        var post = Post.builder().build();
        var postImage = PostImage.builder().storageKey("some-key").build();
        var storedFile = new StoredFile(
            new ByteArrayInputStream(JPEG_BYTES),
            MediaType.IMAGE_JPEG_VALUE,
            JPEG_BYTES.length);

        when(postRepository.findById(1L)).thenReturn(Optional.of(post));
        when(postImageRepository.findByPostId(1L)).thenReturn(Optional.of(postImage));
        when(fileStorageService.download("some-key")).thenReturn(storedFile);

        var result = postImageService.downloadImage(1L, null);

        assertThat(result).isSameAs(storedFile);
    }

    @Test
    void downloadImage_throwsEntityNotFoundException_whenPostHasNoImage() {
        var post = Post.builder().build();

        when(postRepository.findById(1L)).thenReturn(Optional.of(post));
        when(postImageRepository.findByPostId(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> postImageService.downloadImage(1L, null))
            .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void downloadImage_returnsStoredFile_whenPrivatePostBelongsToUser() {
        var authorId = UUID.randomUUID();
        var post = Post.builder()
            .authorId(authorId)
            .isPrivate(true)
            .build();

        var postImage = PostImage.builder().storageKey("some-key").build();
        var storedFile = new StoredFile(
            new ByteArrayInputStream(JPEG_BYTES),
            MediaType.IMAGE_JPEG_VALUE,
            JPEG_BYTES.length
        );

        when(postRepository.findById(1L)).thenReturn(Optional.of(post));
        when(postImageRepository.findByPostId(1L)).thenReturn(Optional.of(postImage));
        when(fileStorageService.download("some-key")).thenReturn(storedFile);

        var result = postImageService.downloadImage(1L, authorId);

        assertThat(result).isSameAs(storedFile);
    }


    @Test
    void downloadImage_throwsEntityNotFoundException_whenPrivatePostBelongsToAnotherUser() {
        var post = Post.builder()
            .authorId(UUID.randomUUID())
            .isPrivate(true)
            .build();

        var otherUserId = UUID.randomUUID();

        when(postRepository.findById(1L)).thenReturn(Optional.of(post));

        assertThatThrownBy(() -> postImageService.downloadImage(1L, otherUserId))
            .isInstanceOf(EntityNotFoundException.class);

        verify(postImageRepository, never()).findByPostId(1L);
        verify(fileStorageService, never()).download(anyString());
    }
}
