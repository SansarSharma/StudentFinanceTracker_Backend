package com.studentfinancetracker.systemService.Exception;

import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests SystemExceptionHandler. systemService is internal only, so its contract is 200 or 400, with
 * 500 as the safety net: a validation failure is a 400 with one detail per field, an unreadable
 * body is a 400, a ResponseStatusException keeps its status and reason (a generic message when it
 * has none), and anything else is a 500 that never returns the internal message.
 *
 * Notes:
 *   - The @Size limits on RecordEventRequest turn an oversized value into a clean 400 instead of a
 *     failed insert.
 */
class SystemExceptionHandlerTest {

    private final SystemExceptionHandler handler = new SystemExceptionHandler();

    private static void assertError(ResponseEntity<ErrorResponse> response, int status, String message) {
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(status);
        assertThat(response.getBody().message()).isEqualTo(message);
    }

    @Test
    void oversizedOrMissingEventFields_are400_withFieldDetails() {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "recordEventRequest");
        bindingResult.addError(new FieldError("recordEventRequest", "eventType", "size must be between 0 and 50"));
        bindingResult.addError(new FieldError("recordEventRequest", "message", "must not be blank"));
        MethodArgumentNotValidException exception = mock(MethodArgumentNotValidException.class);
        when(exception.getBindingResult()).thenReturn(bindingResult);

        ResponseEntity<ErrorResponse> response = handler.handle(exception);

        assertError(response, 400, "Validation failed");
        assertThat(response.getBody().details())
                .containsExactly("eventType: size must be between 0 and 50", "message: must not be blank");
    }

    @Test
    void malformedBody_is400() {
        assertError(handler.handle(mock(HttpMessageNotReadableException.class)), 400, "Malformed or missing request body");
    }

    @Test
    void responseStatusException_keepsItsStatusAndReason() {
        assertError(handler.handle(new ResponseStatusException(HttpStatus.CONFLICT, "already saved")), 409, "already saved");
    }

    @Test
    void responseStatusException_withoutReason_usesAGenericMessage() {
        assertError(handler.handle(new ResponseStatusException(HttpStatus.GONE)), 410, "Request failed");
    }

    @Test
    void unexpectedError_is500_andNeverLeaksTheInternalMessage() {
        ResponseEntity<ErrorResponse> response = handler.handle(new IllegalStateException("db password is hunter2"));

        assertError(response, 500, "An unexpected error occurred");
        assertThat(response.getBody().message()).doesNotContain("hunter2");
    }

}
