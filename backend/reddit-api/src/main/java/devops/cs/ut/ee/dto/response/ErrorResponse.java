package devops.cs.ut.ee.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDateTime;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(
    LocalDateTime timestamp,
    ErrorCode code,
    String message,
    Object details
) {

    public static ErrorResponse of(ErrorCode code, String message) {
        return new ErrorResponse(LocalDateTime.now(), code, message, null);
    }

    public static ErrorResponse of(ErrorCode code, String message, Object details) {
        return new ErrorResponse(LocalDateTime.now(), code, message, details);
    }
}
