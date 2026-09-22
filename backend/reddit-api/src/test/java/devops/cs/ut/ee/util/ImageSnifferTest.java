package devops.cs.ut.ee.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

class ImageSnifferTest {

    @Test
    void detectContentType_returnsImageJpeg_forJpegSignature() {
        byte[] header = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00};

        assertThat(ImageSniffer.detectContentType(header)).isEqualTo(MediaType.IMAGE_JPEG_VALUE);
    }

    @Test
    void detectContentType_returnsImagePng_forPngSignature() {
        byte[] header = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00,
        };

        assertThat(ImageSniffer.detectContentType(header)).isEqualTo(MediaType.IMAGE_PNG_VALUE);
    }

    @Test
    void detectContentType_returnsImageGif_forGifSignature() {
        byte[] header = {0x47, 0x49, 0x46, 0x38, 0x39, 0x61};

        assertThat(ImageSniffer.detectContentType(header)).isEqualTo(MediaType.IMAGE_GIF_VALUE);
    }

    @Test
    void detectContentType_returnsNull_forUnrecognizedBytes() {
        byte[] header = "<script>alert(1)</script>".getBytes();

        assertThat(ImageSniffer.detectContentType(header)).isNull();
    }

    @Test
    void detectContentType_returnsNull_whenHeaderShorterThanAnySignature() {
        byte[] header = {(byte) 0xFF, (byte) 0xD8};

        assertThat(ImageSniffer.detectContentType(header)).isNull();
    }
}
