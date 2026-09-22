package devops.cs.ut.ee.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import devops.cs.ut.ee.exception.InvalidFileException;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

class PostImageValidatorTest {

    private static final byte[] JPEG_BYTES = {
        (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00, 0x01, 0x02,
    };

    @Test
    void validateAndDetectContentType_returnsSniffedType_forValidImage() {
        var file = new MockMultipartFile("file", "cat.jpg", "image/jpeg", JPEG_BYTES);

        assertThat(PostImageValidator.validateAndDetectContentType(file)).isEqualTo(MediaType.IMAGE_JPEG_VALUE);
    }

    @Test
    void validateAndDetectContentType_throwsInvalidFileException_whenFileIsEmpty() {
        var file = new MockMultipartFile("file", "cat.jpg", "image/jpeg", new byte[0]);

        assertThatThrownBy(() -> PostImageValidator.validateAndDetectContentType(file))
            .isInstanceOf(InvalidFileException.class);
    }

    @Test
    void validateAndDetectContentType_throwsInvalidFileException_whenFileExceedsMaxSize() {
        var oversized = new byte[6 * 1024 * 1024];
        var file = new MockMultipartFile("file", "cat.jpg", "image/jpeg", oversized);

        assertThatThrownBy(() -> PostImageValidator.validateAndDetectContentType(file))
            .isInstanceOf(InvalidFileException.class);
    }

    @Test
    void validateAndDetectContentType_throwsInvalidFileException_whenBytesDoNotMatchAnyImageFormat() {
        var file = new MockMultipartFile(
            "file", "notreally.jpg", "image/jpeg", "<script>alert(1)</script>".getBytes());

        assertThatThrownBy(() -> PostImageValidator.validateAndDetectContentType(file))
            .isInstanceOf(InvalidFileException.class);
    }
}
