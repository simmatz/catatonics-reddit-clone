package devops.cs.ut.ee.service;

import devops.cs.ut.ee.dto.response.StoredFile;
import devops.cs.ut.ee.exception.StorageException;
import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import jakarta.annotation.PostConstruct;
import java.io.InputStream;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MinioFileStorageService implements FileStorageService {

    private static final String CONTENT_TYPE_HEADER = "Content-Type";
    private static final String CONTENT_LENGTH_HEADER = "Content-Length";

    private final MinioClient minioClient;

    @Value("${storage.bucket}")
    private String bucket;

    @PostConstruct
    void ensureBucketExists() {
        try {
            var exists = minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucket).build());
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
            minioClient.putObject(
                PutObjectArgs.builder()
                    .bucket(bucket)
                    .object(key)
                    .stream(data, size, -1L)
                    .contentType(contentType)
                    .build());
        } catch (Exception e) {
            throw new StorageException("Failed to upload object: " + key, e);
        }
    }

    @Override
    public StoredFile download(String key) {
        try {
            var object = minioClient.getObject(GetObjectArgs.builder().bucket(bucket).object(key).build());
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
            minioClient.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(key).build());
        } catch (Exception e) {
            throw new StorageException("Failed to delete object: " + key, e);
        }
    }
}
