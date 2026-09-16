package devops.cs.ut.ee.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "subreddits")
public class Subreddit extends BaseEntity {

    @Column(nullable = false, unique = true, length = 50)
    private String name;
}
