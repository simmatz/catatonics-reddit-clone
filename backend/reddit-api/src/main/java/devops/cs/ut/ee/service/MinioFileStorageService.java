package devops.cs.ut.ee.service;

import devops.cs.ut.ee.dto.response.StoredFile;
import devops.cs.ut.ee.exception.StorageException;
import devops.cs.ut.ee.util.BoundedRetry;
import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.errors.ServerException;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.io.InputStream;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MinioFileStorageService implements FileStorageService {

    private static final String CONTENT_TYPE_HEADER = "Content-Type";
    private static final String CONTENT_LENGTH_HEADER = "Content-Length";
    private static final AttributeKey<String> RPC_SYSTEM = AttributeKey.stringKey("rpc.system");
    private static final AttributeKey<String> RPC_METHOD = AttributeKey.stringKey("rpc.method");
    private static final AttributeKey<String> S3_BUCKET = AttributeKey.stringKey("aws.s3.bucket");
    private static final AttributeKey<String> S3_KEY = AttributeKey.stringKey("aws.s3.key");

    private final MinioClient minioClient;
    private final Tracer tracer;
    private final BoundedRetry storageRetry;

    @Value("${storage.bucket}")
    private String bucket;

    @PostConstruct
    void ensureBucketExists() {
        try {
            var exists = withRetry("BucketExists", "", ()
                -> minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucket).build()));
            if (!exists) {
                minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
            }
        } catch (Exception e) {
            throw new StorageException("Failed to ensure storage bucket exists: " + bucket, e);
        }
    }

    @Override
    public void upload(String key, InputStream data, long size, String contentType) {
        try {
            traced("PutObject", key, () -> minioClient.putObject(
                PutObjectArgs.builder()
                    .bucket(bucket)
                    .object(key)
                    .stream(data, size, -1L)
                    .contentType(contentType)
                    .build()));
        } catch (Exception e) {
            throw new StorageException("Failed to upload object: " + key, e);
        }
    }

    @Override
    public StoredFile download(String key) {
        try {
            var object = withRetry("GetObject", key,
                () -> minioClient.getObject(GetObjectArgs.builder().bucket(bucket).object(key).build()));
            var contentType = object.headers().get(CONTENT_TYPE_HEADER);
            var size = Long.parseLong(object.headers().get(CONTENT_LENGTH_HEADER));

            return new StoredFile(object, contentType, size);
        } catch (Exception e) {
            throw new StorageException("Failed to download object: " + key, e);
        }
    }

    @Override
    public void delete(String key) {
        try {
            traced("DeleteObject", key, () -> {
                minioClient.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(key).build());
                return null;
            });
        } catch (Exception e) {
            throw new StorageException("Failed to delete object: " + key, e);
        }
    }

    private <T> T withRetry(String operation, String key, StorageCall<T> call) throws Exception {
        return storageRetry.call(() -> traced(operation, key, call), MinioFileStorageService::isTransient);
    }

    private static boolean isTransient(Exception e) {
        if (e instanceof ServerException) {
            return true;
        }
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof IOException) {
                return true;
            }
        }
        return false;
    }

    private <T> T traced(String operation, String key, StorageCall<T> call) throws Exception {
        Span span = tracer.spanBuilder("S3 " + operation)
            .setSpanKind(SpanKind.CLIENT)
            .setAttribute(RPC_SYSTEM, "aws-api")
            .setAttribute(RPC_METHOD, operation)
            .setAttribute(S3_BUCKET, bucket)
            .setAttribute(S3_KEY, key)
            .startSpan();
        try (Scope ignored = span.makeCurrent()) {
            return call.run();
        } catch (Exception e) {
            span.recordException(e);
            span.setStatus(StatusCode.ERROR);
            throw e;
        } finally {
            span.end();
        }
    }

    @FunctionalInterface
    private interface StorageCall<T> {
        T run() throws Exception;
    }
}
