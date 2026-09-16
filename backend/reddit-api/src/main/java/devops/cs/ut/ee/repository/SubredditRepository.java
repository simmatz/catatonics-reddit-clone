package devops.cs.ut.ee.repository;

import devops.cs.ut.ee.entity.Subreddit;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubredditRepository extends JpaRepository<Subreddit, Long> {

    Optional<Subreddit> findByName(String name);
}
