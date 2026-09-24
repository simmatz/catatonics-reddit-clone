package devops.cs.ut.ee.dto.response;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.junit.jupiter.api.Test;

public class ErrorResponseTest {
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @Test
    void errorResponseContainsCodeAndMessage() throws Exception {
        ErrorResponse response = ErrorResponse.of(
            ErrorCode.ENTITY_NOT_FOUND,
            "Post 123 not found"
        );

        String json = objectMapper.writeValueAsString(response);

        assertTrue(json.contains("\"code\":\"ENTITY_NOT_FOUND\""));
        assertTrue(json.contains("\"message\":\"Post 123 not found\""));
        assertFalse(json.contains("\"details\""));
    }

    @Test
    void errorResponseContainsDetailsWhenProvided() throws Exception {
        ErrorResponse response = ErrorResponse.of(
            ErrorCode.MAX_UPLOAD_SIZE_EXCEEDED,
            "The uploaded image is too large",
            Map.of("maxFileSize", 5242880)
        );

        String json = objectMapper.writeValueAsString(response);

        assertTrue(json.contains("\"code\":\"MAX_UPLOAD_SIZE_EXCEEDED\""));
        assertTrue(json.contains("\"details\""));
        assertTrue(json.contains("\"maxFileSize\":5242880"));
    }

    @Test
    void failtest() {
        assertEquals(1, 2);
    }
}
