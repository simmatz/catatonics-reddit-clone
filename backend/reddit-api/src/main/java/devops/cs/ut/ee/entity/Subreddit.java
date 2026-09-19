package devops.cs.ut.ee.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;

@Getter
@Setter
@Entity
@Table(name = "subreddits")
@BatchSize(size = 100)
public class Subreddit extends BaseEntity {

    @Column(nullable = false, unique = true, length = 50)
    private String name;
}
