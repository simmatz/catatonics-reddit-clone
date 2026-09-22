package devops.cs.ut.ee.mappers;

import static org.assertj.core.api.Assertions.assertThat;

import devops.cs.ut.ee.entity.Post;
import devops.cs.ut.ee.entity.PostImage;
import org.junit.jupiter.api.Test;

class PostImageMapperTest {

    private final PostImageMapper postImageMapper = new PostImageMapper();

    @Test
    void toEntity_mapsAllFieldsFromArgs() {
        var post = Post.builder().build();

        var postImage = postImageMapper.toEntity(post, "storage-key", "image/png", 123L, "cat.png");

        assertThat(postImage.getPost()).isSameAs(post);
        assertThat(postImage.getStorageKey()).isEqualTo("storage-key");
        assertThat(postImage.getContentType()).isEqualTo("image/png");
        assertThat(postImage.getSizeBytes()).isEqualTo(123L);
        assertThat(postImage.getOriginalFilename()).isEqualTo("cat.png");
    }

    @Test
    void updateEntity_overwritesFieldsOnTheSameInstance() {
        var post = Post.builder().build();
        var postImage = PostImage.builder().post(post).storageKey("old-key").build();

        postImageMapper.updateEntity(postImage, "new-key", "image/gif", 456L, "dog.gif");

        assertThat(postImage.getPost()).isSameAs(post);
        assertThat(postImage.getStorageKey()).isEqualTo("new-key");
        assertThat(postImage.getContentType()).isEqualTo("image/gif");
        assertThat(postImage.getSizeBytes()).isEqualTo(456L);
        assertThat(postImage.getOriginalFilename()).isEqualTo("dog.gif");
    }
}
