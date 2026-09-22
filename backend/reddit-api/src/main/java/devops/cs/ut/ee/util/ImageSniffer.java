package devops.cs.ut.ee.util;

import org.springframework.http.MediaType;

/**
 * Detects an image's real format from its magic bytes, instead of trusting the
 * client-supplied Content-Type header or file extension, which are trivially spoofable.
 */
public final class ImageSniffer {

    // SOI (Start Of Image) marker FFD8 followed by the next marker's leading FF byte -
    // every JPEG/JFIF file starts with this (ITU-T T.81, Annex B.1.1.3).
    private static final byte[] JPEG_SIGNATURE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};

    // The fixed 8-byte PNG signature defined by the PNG spec itself (W3C PNG spec,
    // section 5.2), chosen to detect common file-transfer corruption (CR/LF translation,
    // high-bit stripping, DOS EOF truncation at 0x1A).
    private static final byte[] PNG_SIGNATURE = {
        (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    };

    // ASCII "GIF8", the common prefix of both the GIF87a and GIF89a header signatures.
    private static final byte[] GIF_SIGNATURE = {0x47, 0x49, 0x46, 0x38};

    private ImageSniffer() {
    }

    public static String detectContentType(byte[] header) {
        if (startsWith(header, JPEG_SIGNATURE)) {
            return MediaType.IMAGE_JPEG_VALUE;
        }
        if (startsWith(header, PNG_SIGNATURE)) {
            return MediaType.IMAGE_PNG_VALUE;
        }
        if (startsWith(header, GIF_SIGNATURE)) {
            return MediaType.IMAGE_GIF_VALUE;
        }
        return null;
    }

    private static boolean startsWith(byte[] data, byte[] signature) {
        if (data.length < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if (data[i] != signature[i]) {
                return false;
            }
        }
        return true;
    }
}
