package devops.cs.ut.ee.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.UniqueConstraint;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;
import lombok.Builder;

@Getter
@Setter
@Builder
@Entity
@Table(name = "votes", uniqueConstraints = @UniqueConstraint(columnNames = {"post_id", "user_id"}))
public class Vote extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "post_id", nullable = false)
    private Post post;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private Short value;

    @Transient
    public VoteType getVoteType() {
        return value == 1 ? VoteType.UPVOTE : VoteType.DOWNVOTE;
    }

    public void setVoteType(VoteType voteType) {
        this.value = (short) (voteType == VoteType.UPVOTE ? 1 : -1);
    }
}
