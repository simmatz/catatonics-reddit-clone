package devops.cs.ut.ee.util;

import devops.cs.ut.ee.exception.InvalidFileException;
import java.io.IOException;
import java.io.UncheckedIOException;
import org.springframework.web.multipart.MultipartFile;


public final class PostImageValidator {

    private static final long MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024;
    private static final int SIGNATURE_HEADER_BYTES = 12;

    private PostImageValidator() {
    }

    public static String validateAndDetectContentType(MultipartFile file) {
        if (file.isEmpty()) {
            throw new InvalidFileException("File must not be empty");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new InvalidFileException("File exceeds the maximum allowed size of 5MB");
        }

        var contentType = ImageSniffer.detectContentType(readHeader(file));
        if (contentType == null) {
            throw new InvalidFileException("File is not a recognized JPEG, PNG, or GIF image");
        }

        return contentType;
    }

    private static byte[] readHeader(MultipartFile file) {
        try (var data = file.getInputStream()) {
            return data.readNBytes(SIGNATURE_HEADER_BYTES);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read uploaded file", e);
        }
    }
}
