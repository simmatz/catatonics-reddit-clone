package devops.cs.ut.ee.dto.response;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;
import com.fasterxml.jackson.databind.ObjectMapper;

public class ErrorResponseTest {
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @Test
    void errorResponseContainsCodeAndMessage() throws Exception {
        ErrorResponse response = ErrorResponse.of(
            "ENTITY_NOT_FOUND",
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
            "IMAGE_TOO_LARGE",
            "The uploaded image is too large",
            Map.of("maxFileSize", 5242880)
        );

        String json = objectMapper.writeValueAsString(response);

        assertTrue(json.contains("\"code\":\"IMAGE_TOO_LARGE\""));
        assertTrue(json.contains("\"details\""));
        assertTrue(json.contains("\"maxFileSize\":5242880"));
    }
}
