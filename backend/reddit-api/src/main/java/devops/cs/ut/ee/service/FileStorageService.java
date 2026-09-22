package devops.cs.ut.ee.service;

import devops.cs.ut.ee.dto.response.StoredFile;
import java.io.InputStream;

public interface FileStorageService {

    void upload(String key, InputStream data, long size, String contentType);

    StoredFile download(String key);

    void delete(String key);
}
