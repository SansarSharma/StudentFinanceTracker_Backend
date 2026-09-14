package com.studentfinancetracker.csvService.Exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Turns every exception thrown by csvService controllers into an ErrorResponse with the right
 * status. It is scoped to this module's package, so it never handles another module's errors.
 *
 * Mapping:
 *   - CsvValidationException: 400, with one entry in details per problem found in the file.
 *   - WorksheetAccessException: 404.
 *   - Bad or missing parameter, missing file part, malformed multipart request: 400.
 *   - An upload larger than the configured multipart limit: 413.
 *   - A failed call to worksheetService or transactionService: 503. The failure is logged in one
 *     line, without a stack trace, because timeouts and refused connections are expected failure
 *     modes.
 *   - Unsupported media type: 415. Unsupported method: 405.
 *   - Anything else: 500 with a generic message. The cause is logged with its stack trace, never
 *     returned.
 *
 * Used by: Spring MVC, for CsvController and InternalCsvController.
 * Uses: ErrorResponse.
 */
@RestControllerAdvice(basePackages = "com.studentfinancetracker.csvService")
public class CsvExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(CsvExceptionHandler.class);

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handle(Exception exception) {
        return switch (exception) {
            case CsvValidationException ex                  -> createValidationError(ex);
            case WorksheetAccessException ex                -> createNotFound(ex.getMessage());
            case MethodArgumentTypeMismatchException ex     -> createBadRequest("Invalid parameter: " + ex.getName());
            case MissingServletRequestParameterException ex -> createBadRequest("Missing required parameter: " + ex.getParameterName());
            case MissingServletRequestPartException ex      -> createBadRequest("Missing required file part: " + ex.getRequestPartName());
            case MaxUploadSizeExceededException ex         -> createPayloadTooLarge();
            case MultipartException ex                      -> createBadRequest("Malformed multipart request");
            case RestClientException ex                     -> createUpstreamUnavailable(ex);
            case HttpMediaTypeNotSupportedException ex     -> createUnsupportedMediaType();
            case HttpRequestMethodNotSupportedException ex -> createMethodNotAllowed(ex);
            case ResponseStatusException ex                -> createFromStatus(ex);
            default                                         -> createInternalServerError(exception);
        };
    }

    private ResponseEntity<ErrorResponse> createValidationError(CsvValidationException exception) {
        return ResponseEntity.badRequest()
                .body(ErrorResponse.of(400, "Bad Request", "CSV validation failed", exception.getDetails()));
    }

    private ResponseEntity<ErrorResponse> createBadRequest(String message) {
        return ResponseEntity.badRequest().body(ErrorResponse.of(400, "Bad Request", message));
    }

    private ResponseEntity<ErrorResponse> createNotFound(String message) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse.of(404, "Not Found", message));
    }

    private ResponseEntity<ErrorResponse> createUpstreamUnavailable(RestClientException exception) {
        log.warn("Upstream call failed in csvService -> 503: {}", exception.toString());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ErrorResponse.of(503, "Service Unavailable", "An upstream service (transaction or worksheet) is unavailable"));
    }

    private ResponseEntity<ErrorResponse> createInternalServerError(Exception exception) {
        log.error("Unhandled exception in csvService -> 500", exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ErrorResponse.of(500, "Internal Server Error", "An unexpected error occurred"));
    }

    private ResponseEntity<ErrorResponse> createUnsupportedMediaType() {
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .body(ErrorResponse.of(415, "Unsupported Media Type", "Request Content-Type is not supported"));
    }

    private ResponseEntity<ErrorResponse> createMethodNotAllowed(HttpRequestMethodNotSupportedException exception) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(ErrorResponse.of(405, "Method Not Allowed", "HTTP method " + exception.getMethod() + " is not supported here"));
    }

    private ResponseEntity<ErrorResponse> createPayloadTooLarge() {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(ErrorResponse.of(413, "Payload Too Large", "The uploaded file exceeds the maximum allowed size"));
    }

    private ResponseEntity<ErrorResponse> createFromStatus(ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode())
                .body(ErrorResponse.of(exception.getStatusCode().value(), "Error",
                        exception.getReason() != null ? exception.getReason() : "Request failed"));
    }

}
