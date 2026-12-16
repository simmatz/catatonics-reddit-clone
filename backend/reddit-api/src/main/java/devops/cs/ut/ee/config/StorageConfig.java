package devops.cs.ut.ee.config;

import devops.cs.ut.ee.util.BoundedRetry;
import io.minio.MinioClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class StorageConfig {

    @Bean
    public MinioClient minioClient(
        @Value("${storage.endpoint}") String endpoint,
        @Value("${storage.access-key}") String accessKey,
        @Value("${storage.secret-key}") String secretKey,
        @Value("${storage.timeout.connect:2s}") Duration connectTimeout,
        @Value("${storage.timeout.write:3s}") Duration writeTimeout,
        @Value("${storage.timeout.read:3s}") Duration readTimeout
    ) {
        var client = MinioClient.builder()
            .endpoint(endpoint)
            .credentials(accessKey, secretKey)
            .build();
        client.setTimeout(connectTimeout.toMillis(), writeTimeout.toMillis(), readTimeout.toMillis());
        return client;
    }

    @Bean
    public BoundedRetry storageRetry(
        @Value("${storage.retry.max-attempts:3}") int maxAttempts,
        @Value("${storage.retry.base-delay:100ms}") Duration baseDelay,
        @Value("${storage.retry.max-delay:500ms}") Duration maxDelay
    ) {
        return new BoundedRetry(maxAttempts, baseDelay.toMillis(), maxDelay.toMillis());
    }
}
