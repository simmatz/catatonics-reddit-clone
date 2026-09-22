package devops.cs.ut.ee.repository;

import devops.cs.ut.ee.entity.PostImage;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PostImageRepository extends JpaRepository<PostImage, Long> {

    Optional<PostImage> findByPostId(Long postId);

    @Query("SELECT pi.post.id FROM PostImage pi WHERE pi.post.id IN :postIds")
    Set<Long> findPostIdsWithImage(@Param("postIds") Set<Long> postIds);
}
