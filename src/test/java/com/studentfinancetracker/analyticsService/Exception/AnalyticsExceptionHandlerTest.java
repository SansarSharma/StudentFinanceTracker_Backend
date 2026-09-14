package com.studentfinancetracker.analyticsService.Exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import org.junit.jupiter.api.Test;

import static com.studentfinancetracker.analyticsService.TestData.SANSAR_TWO_WORKSHEET_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests AnalyticsExceptionHandler: every exception maps to its documented status and message, and
 * an unexpected error answers 500 without exposing its internal message.
 *
 * Uses: TestData.
 */
class AnalyticsExceptionHandlerTest {

    private final AnalyticsExceptionHandler handler = new AnalyticsExceptionHandler();

    private static void assertError(ResponseEntity<ErrorResponse> response, int status, String message) {
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo(status);
        assertThat(response.getBody().message()).isEqualTo(message);
    }

    @Test
    void worksheetNotYoursOrMissing_is404_neverForbidden() {
        assertError(handler.handle(new WorksheetAccessException(SANSAR_TWO_WORKSHEET_ID)),
                404, "Worksheet not found: " + SANSAR_TWO_WORKSHEET_ID);
    }

    @Test
    void unknownGroupBy_is400() {
        MethodArgumentTypeMismatchException exception = mock(MethodArgumentTypeMismatchException.class);
        when(exception.getName()).thenReturn("groupBy");

        assertError(handler.handle(exception), 400, "Invalid parameter: groupBy");
    }

    @Test
    void missingWorksheetId_is400() {
        assertError(handler.handle(new MissingServletRequestParameterException("worksheetId", "Long")),
                400, "Missing required parameter: worksheetId");
    }

    @Test
    void upstreamUnreachable_is503() {
        assertError(handler.handle(new ResourceAccessException("Read timed out")),
                503, "An upstream service is currently unavailable");
    }

    @Test
    void wrongContentType_is415() {
        assertError(handler.handle(new HttpMediaTypeNotSupportedException("text/xml")),
                415, "Request Content-Type is not supported");
    }

    @Test
    void wrongMethod_is405() {
        assertError(handler.handle(new HttpRequestMethodNotSupportedException("POST")),
                405, "HTTP method POST is not supported here");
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
