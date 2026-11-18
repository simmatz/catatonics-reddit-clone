package devops.cs.ut.ee;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class RedditApiApplication {

    static void main(String[] args) {
        SpringApplication.run(RedditApiApplication.class, args);
    }
}
