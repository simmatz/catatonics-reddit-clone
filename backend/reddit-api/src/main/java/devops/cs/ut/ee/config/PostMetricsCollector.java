package devops.cs.ut.ee.config;

import devops.cs.ut.ee.repository.PostRepository;
import io.opentelemetry.api.metrics.Meter;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class PostMetricsCollector {

    private static final Logger LOG = LoggerFactory.getLogger(PostMetricsCollector.class);
    private static final long NOT_LOADED = -1;

    private final PostRepository postRepository;
    private final AtomicLong cachedPostCount = new AtomicLong(NOT_LOADED);

    public PostMetricsCollector(PostRepository postRepository, Meter meter) {
        this.postRepository = postRepository;

        meter.gaugeBuilder("reddit.posts.existing")
            .ofLongs()
            .setDescription("Number of posts in the database")
            .buildWithCallback(measurement -> {
                long count = cachedPostCount.get();
                // Until the first successful DB read, report nothing instead of a misleading 0
                if (count != NOT_LOADED) {
                    measurement.record(count);
                }
            });
    }

    @Scheduled(fixedRate = 60_000)
    public void refreshPostCount() {
        try {
            cachedPostCount.set(postRepository.count());
        } catch (RuntimeException e) {
            LOG.warn("Could not refresh post count: {}", e.getMessage());
        }
    }
}
