package devops.cs.ut.ee.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR;
import static org.springframework.http.HttpStatus.NOT_FOUND;

import devops.cs.ut.ee.dto.response.ErrorCode;
import devops.cs.ut.ee.exception.EntityNotFoundException;
import devops.cs.ut.ee.exception.InvalidCursorException;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

public class GlobalExceptionHandlerTest {
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void entityNotFoundReturnsCorrectErrorResponse() {
        var exception = new EntityNotFoundException("Post 123 not found");

        var response = handler.handleEntityNotFound(exception);

        assertEquals(NOT_FOUND, response.getStatusCode());
        assertEquals(MediaType.APPLICATION_JSON, response.getHeaders().getContentType());

        var body = response.getBody();
        assertNotNull(body);
        assertEquals(ErrorCode.ENTITY_NOT_FOUND, body.code());
        assertEquals("Post 123 not found", body.message());
        assertNull(body.details());
    }

    @Test
    void invalidCursorReturnsCorrectErrorResponse() {
        var exception = new InvalidCursorException("Invalid cursor");

        var response = handler.handleInvalidCursor(exception);

        assertEquals(BAD_REQUEST, response.getStatusCode());

        var body = response.getBody();
        assertNotNull(body);
        assertEquals(ErrorCode.INVALID_CURSOR, body.code());
        assertEquals("Invalid cursor", body.message());
        assertNull(body.details());
    }

    @Test
    void unexpectedErrorReturnsInternalServerError() {
        var exception = new RuntimeException("Database connection failed");

        var response = handler.handleUnexpected(exception);

        assertEquals(INTERNAL_SERVER_ERROR, response.getStatusCode());

        var body = response.getBody();
        assertNotNull(body);
        assertEquals(ErrorCode.INTERNAL_SERVER_ERROR, body.code());
        assertEquals("Internal server error", body.message());
        assertNull(body.details());
    }

    @Test
    void validationErrorReturnsCorrectErrorResponse() {
        var exception = mock(MethodArgumentNotValidException.class);

        var bindingResult = new org.springframework.validation.BeanPropertyBindingResult(
            new Object(),
            "request"
        );

        bindingResult.addError(new FieldError(
            "request",
            "authorName",
            "size must be between 0 and 255"
        ));

        when(exception.getBindingResult()).thenReturn(bindingResult);

        var response = handler.handleValidation(exception);

        assertEquals(BAD_REQUEST, response.getStatusCode());

        var body = response.getBody();
        assertNotNull(body);
        assertEquals(ErrorCode.VALIDATION_ERROR, body.code());
        assertEquals(
            "authorName: size must be between 0 and 255",
            body.message()
        );
        assertNull(body.details());
    }
}
