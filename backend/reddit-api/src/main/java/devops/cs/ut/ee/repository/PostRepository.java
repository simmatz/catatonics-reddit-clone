package devops.cs.ut.ee.repository;

import devops.cs.ut.ee.entity.Post;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.ScrollPosition;
import org.springframework.data.domain.Window;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PostRepository extends JpaRepository<Post, Long> {
    Window<Post> findByIsPrivateFalseOrderByCreatedAtDescIdDesc(Limit limit, ScrollPosition position);

    List<Post> findByAuthorIdOrderByCreatedAtDescIdDesc(UUID authorId);
}
