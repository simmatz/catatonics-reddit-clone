package devops.cs.ut.ee.repository;

import devops.cs.ut.ee.entity.Post;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PostRepository extends JpaRepository<Post, Long> {
}
