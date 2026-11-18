package devops.cs.ut.ee.config;

import devops.cs.ut.ee.repository.PostRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;


@Component
public class PostMetricsCollector {

    private final PostRepository postRepository;
    private final AtomicLong cachedPostCount = new AtomicLong(0);

    public PostMetricsCollector(PostRepository postRepository, MeterRegistry registry) {
        this.postRepository = postRepository;

        Gauge.builder("posts_existing", cachedPostCount, AtomicLong::get)
            .description("Total number of posts existing in the system")
            .register(registry);

        refreshPostCount();
    }

    // Refresh every 60 seconds
    @Scheduled(fixedRate = 60000)
    public void refreshPostCount() {
        try {
            long count = postRepository.count();
            cachedPostCount.set(count);
        } catch (Exception e) {
            // Gracefully handle transient database errors during scrape cycles
        }
    }
}
