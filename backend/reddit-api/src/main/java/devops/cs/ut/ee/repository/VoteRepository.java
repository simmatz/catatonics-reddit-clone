package devops.cs.ut.ee.repository;

import devops.cs.ut.ee.entity.Vote;
import devops.cs.ut.ee.projection.PostVoteTotal;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface VoteRepository extends JpaRepository<Vote, Long> {

    @Query("SELECT COALESCE(SUM(v.value), 0) FROM Vote v WHERE v.post.id = :postId")
    Long sumValueByPostId(@Param("postId") Long postId);

    @Query("SELECT v.post.id AS postId, COALESCE(SUM(v.value), 0) AS total FROM Vote v "
        + "WHERE v.post.id IN :postIds GROUP BY v.post.id")
    List<PostVoteTotal> sumValuesByPostIds(@Param("postIds") List<Long> postIds);

    Optional<Vote> findByPostIdAndUserId(Long postId, UUID userId);

}
