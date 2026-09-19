package devops.cs.ut.ee.repository;

import devops.cs.ut.ee.entity.Post;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.ScrollPosition;
import org.springframework.data.domain.Window;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PostRepository extends JpaRepository<Post, Long> {

    Window<Post> findByOrderByCreatedAtDescIdDesc(Limit limit, ScrollPosition position);
}
