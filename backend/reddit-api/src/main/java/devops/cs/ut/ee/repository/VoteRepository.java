package devops.cs.ut.ee.repository;

import devops.cs.ut.ee.entity.Vote;
import devops.cs.ut.ee.projection.PostVoteTotal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VoteRepository extends JpaRepository<Vote, Long> {

    Optional<Vote> findByPostIdAndUserId(Long postId, UUID userId);

    @Query("SELECT COALESCE(SUM(v.value), 0) FROM Vote v WHERE v.post.id = :postId")
    Long sumValueByPostId(@Param("postId") Long postId);

    @Query("SELECT v.post.id AS postId, COALESCE(SUM(v.value), 0) AS total FROM Vote v "
        + "WHERE v.post.id IN :postIds GROUP BY v.post.id")
    List<PostVoteTotal> sumValuesByPostIds(@Param("postIds") List<Long> postIds);

    @Modifying
    @Query(
        value = """
            INSERT INTO reddit.votes (post_id, user_id, value, created_at, updated_at)
            VALUES (:postId, :userId, :value, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            ON CONFLICT (post_id, user_id)
            DO UPDATE SET 
                value = EXCLUDED.value,
                updated_at = CURRENT_TIMESTAMP
            """,
        nativeQuery = true)
    void upsertVote(
        @Param("postId") Long postId,
        @Param("userId") UUID userId,
        @Param("value") short value);
}
