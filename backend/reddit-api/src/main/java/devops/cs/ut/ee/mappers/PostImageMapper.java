package devops.cs.ut.ee.mappers;

import devops.cs.ut.ee.entity.Post;
import devops.cs.ut.ee.entity.PostImage;
import org.springframework.stereotype.Component;

@Component
public class PostImageMapper {

    public PostImage toEntity(
        Post post,
        String storageKey,
        String contentType,
        long sizeBytes,
        String originalFilename
    ) {
        return PostImage.builder()
            .post(post)
            .storageKey(storageKey)
            .contentType(contentType)
            .sizeBytes(sizeBytes)
            .originalFilename(originalFilename)
            .build();
    }

    // Mutates the already-persisted entity in place rather than building a fresh one -
    // a builder would produce a detached instance with no id, which Hibernate would then
    // try to INSERT instead of UPDATE.
    public void updateEntity(
        PostImage postImage,
        String storageKey,
        String contentType,
        long sizeBytes,
        String originalFilename
    ) {
        postImage.setStorageKey(storageKey);
        postImage.setContentType(contentType);
        postImage.setSizeBytes(sizeBytes);
        postImage.setOriginalFilename(originalFilename);
    }
}
