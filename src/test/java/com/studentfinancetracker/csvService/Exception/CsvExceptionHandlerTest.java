package com.studentfinancetracker.csvService.Exception;

import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static com.studentfinancetracker.csvService.TestData.SANSAR_TWO_WORKSHEET_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests CsvExceptionHandler: every exception maps to its documented status and message, a rejected
 * file lists its problems in details, and an unexpected error answers 500 without exposing its
 * internal message.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - MaxUploadSizeExceededException is a kind of MultipartException, so the handler must match it
 *     first to answer 413 instead of 400.
 */
class CsvExceptionHandlerTest {

    private final CsvExceptionHandler handler = new CsvExceptionHandler();

    private static void assertError(ResponseEntity<ErrorResponse> response, int status, String message) {
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(status);
        assertThat(response.getBody().message()).isEqualTo(message);
    }

    @Test
    void csvValidation_is400_withEveryProblemListed() {
        List<String> problems = List.of("row 1: invalid category 'TRAVEL'", "row 2: amount must be >= 0");

        ResponseEntity<ErrorResponse> response = handler.handle(new CsvValidationException(problems));

        assertError(response, 400, "CSV validation failed");
        assertThat(response.getBody().details()).containsExactlyElementsOf(problems);
    }

    @Test
    void worksheetNotYoursOrMissing_is404_neverForbidden() {
        assertError(handler.handle(new WorksheetAccessException(SANSAR_TWO_WORKSHEET_ID)),
                404, "Worksheet not found: " + SANSAR_TWO_WORKSHEET_ID);
    }

    @Test
    void oversizedUpload_is413_notThe400ForOtherMultipartProblems() {
        assertError(handler.handle(new MaxUploadSizeExceededException(2_097_152)),
                413, "The uploaded file exceeds the maximum allowed size");
    }

    @Test
    void malformedMultipart_is400() {
        assertError(handler.handle(new MultipartException("Failed to parse multipart servlet request")),
                400, "Malformed multipart request");
    }

    @Test
    void missingFilePart_is400() {
        assertError(handler.handle(new MissingServletRequestPartException("file")), 400, "Missing required file part: file");
    }

    @Test
    void missingWorksheetId_is400() {
        assertError(handler.handle(new MissingServletRequestParameterException("worksheetId", "Long")),
                400, "Missing required parameter: worksheetId");
    }

    @Test
    void nonNumericWorksheetId_is400() {
        MethodArgumentTypeMismatchException exception = mock(MethodArgumentTypeMismatchException.class);
        when(exception.getName()).thenReturn("worksheetId");

        assertError(handler.handle(exception), 400, "Invalid parameter: worksheetId");
    }

    @Test
    void upstreamUnreachable_is503() {
        assertError(handler.handle(new ResourceAccessException("Read timed out")),
                503, "An upstream service (transaction or worksheet) is unavailable");
    }

    @Test
    void wrongContentType_is415() {
        assertError(handler.handle(new HttpMediaTypeNotSupportedException("text/xml")),
                415, "Request Content-Type is not supported");
    }

    @Test
    void wrongMethod_is405() {
        assertError(handler.handle(new HttpRequestMethodNotSupportedException("PUT")),
                405, "HTTP method PUT is not supported here");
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
