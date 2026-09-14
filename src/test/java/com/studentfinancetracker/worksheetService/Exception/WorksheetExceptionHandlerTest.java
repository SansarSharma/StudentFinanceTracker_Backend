package com.studentfinancetracker.worksheetService.Exception;

import com.studentfinancetracker.worksheetService.Model.Worksheet;
import com.studentfinancetracker.worksheetService.TestData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests WorksheetExceptionHandler: each exception maps to its documented status with a clean
 * ErrorResponse body. A worksheet that is missing or not the caller's is 404 either way; a
 * non-numeric path id, a missing parameter, a validation failure, a malformed body and a broken
 * user reference are 400; a wrong content type is 415 and a wrong method is 405; a
 * ResponseStatusException keeps its status and reason (a generic message when it has none); and
 * anything else is a 500 that never returns the internal message.
 *
 * Notes:
 *   - A non-numeric path id such as GET /worksheets/abc is a 400; without its own arm it would fall
 *     through to a 500.
 *   - DELETE /internal/worksheets without userId is a 400 too; without its own arm it would be a
 *     500.
 */
class WorksheetExceptionHandlerTest {

    private final WorksheetExceptionHandler handler = new WorksheetExceptionHandler();
    private TestData.Worksheets worksheets;

    @BeforeEach
    void setUp() {
        TestData.createWorksheets();
        worksheets = TestData.getWorksheets();
    }

    private static void assertError(ResponseEntity<ErrorResponse> response, int status, String message) {
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(status);
        assertThat(response.getBody().message()).isEqualTo(message);
    }

    @Test
    void worksheetNotFound_is404_notYoursAndMissingAlike() {
        Worksheet missing = worksheets.missingWorksheet();
        assertError(handler.handle(new WorksheetNotFoundException(missing.getId())),
                404, "Worksheet not found: " + missing.getId());
    }

    @Test
    void nonNumericPathId_is400_notA500() {
        MethodArgumentTypeMismatchException exception = mock(MethodArgumentTypeMismatchException.class);
        when(exception.getName()).thenReturn("id");

        assertError(handler.handle(exception), 400, "Invalid parameter: id");
    }

    @Test
    void purgeWithoutAUserId_is400_notA500() {
        assertError(handler.handle(new MissingServletRequestParameterException("userId", "Long")),
                400, "Missing required parameter: userId");
    }

    @Test
    void validationFailure_is400_withFieldDetails() {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "worksheetRequest");
        bindingResult.addError(new FieldError("worksheetRequest", "name", "must not be blank"));
        MethodArgumentNotValidException exception = mock(MethodArgumentNotValidException.class);
        when(exception.getBindingResult()).thenReturn(bindingResult);

        ResponseEntity<ErrorResponse> response = handler.handle(exception);

        assertError(response, 400, "Validation failed");
        assertThat(response.getBody().details()).containsExactly("name: must not be blank");
    }

    @Test
    void malformedBody_is400() {
        assertError(handler.handle(mock(HttpMessageNotReadableException.class)), 400, "Malformed or missing request body");
    }

    @Test
    void brokenUserReference_dataIntegrityViolation_is400() {
        assertError(handler.handle(new DataIntegrityViolationException("fk_worksheets_user")),
                400, "Invalid reference (e.g. the userId does not exist)");
    }

    @Test
    void wrongContentType_is415() {
        assertError(handler.handle(new HttpMediaTypeNotSupportedException("text/xml")),
                415, "Request Content-Type is not supported");
    }

    @Test
    void wrongMethod_is405() {
        assertError(handler.handle(new HttpRequestMethodNotSupportedException("PATCH")),
                405, "HTTP method PATCH is not supported here");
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
