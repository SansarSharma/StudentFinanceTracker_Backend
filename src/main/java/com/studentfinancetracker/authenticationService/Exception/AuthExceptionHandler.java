package com.studentfinancetracker.authenticationService.Exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.client.RestClientException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Turns every exception thrown by authenticationService controllers into an ErrorResponse with the
 * right status. It is scoped to this module's package, so it never handles another module's errors.
 *
 * Mapping:
 *   - InvalidCredentialsException: 401.
 *   - AccountNotActiveException: 403.
 *   - RateLimitExceededException: 429, with a Retry-After header.
 *   - RegistrationFailedException, IncorrectPasswordException, validation failure, unreadable body:
 *     400.
 *   - A failed call to userService, adminService, worksheetService or csvService: 503. The failure
 *     is logged in one line, without a stack trace, because timeouts and refused connections are
 *     expected failure modes.
 *   - Unsupported media type: 415. Unsupported method: 405.
 *   - Anything else: 500 with a generic message. The cause is logged with its stack trace, never
 *     returned.
 *
 * Used by: Spring MVC, for AuthController.
 * Uses: ErrorResponse.
 */
@RestControllerAdvice(basePackages = "com.studentfinancetracker.authenticationService")
public class AuthExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(AuthExceptionHandler.class);

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handle(Exception exception) {
        return switch (exception) {
            case InvalidCredentialsException ex     -> createUnauthorized(ex.getMessage());
            case AccountNotActiveException ex        -> createForbidden(ex.getMessage());
            case RegistrationFailedException ex      -> createBadRequest(ex.getMessage());
            case IncorrectPasswordException ex       -> createBadRequest(ex.getMessage());
            case RateLimitExceededException ex       -> createTooManyRequests(ex);
            case MethodArgumentNotValidException ex  -> createValidationError(ex);
            case HttpMessageNotReadableException ex  -> createBadRequest("Malformed or missing request body");
            case RestClientException ex              -> createUpstreamUnavailable(ex);
            case HttpMediaTypeNotSupportedException ex     -> createUnsupportedMediaType();
            case HttpRequestMethodNotSupportedException ex -> createMethodNotAllowed(ex);
            case ResponseStatusException ex                -> createFromStatus(ex);
            default                                  -> createInternalServerError(exception);
        };
    }

    private ResponseEntity<ErrorResponse> createTooManyRequests(RateLimitExceededException exception) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header("Retry-After", String.valueOf(exception.getRetryAfterSeconds()))
                .body(ErrorResponse.rateLimited(exception.getMessage(), exception.getRetryAfterSeconds()));
    }

    private ResponseEntity<ErrorResponse> createBadRequest(String message) {
        return ResponseEntity.badRequest().body(ErrorResponse.of(400, "Bad Request", message));
    }

    private ResponseEntity<ErrorResponse> createUnauthorized(String message) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ErrorResponse.of(401, "Unauthorized", message));
    }

    private ResponseEntity<ErrorResponse> createForbidden(String message) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ErrorResponse.of(403, "Forbidden", message));
    }

    private ResponseEntity<ErrorResponse> createValidationError(MethodArgumentNotValidException exception) {
        List<String> details = exception.getBindingResult().getFieldErrors().stream()
                .map(fieldError -> fieldError.getField() + ": " + fieldError.getDefaultMessage())
                .toList();
        return ResponseEntity.badRequest().body(ErrorResponse.of(400, "Bad Request", "Validation failed", details));
    }

    private ResponseEntity<ErrorResponse> createUpstreamUnavailable(RestClientException exception) {
        log.warn("Upstream call failed in authenticationService -> 503: {}", exception.toString());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ErrorResponse.of(503, "Service Unavailable", "A credential service is currently unavailable"));
    }

    private ResponseEntity<ErrorResponse> createInternalServerError(Exception exception) {
        log.error("Unhandled exception in authenticationService -> 500", exception);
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

    private ResponseEntity<ErrorResponse> createFromStatus(ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode())
                .body(ErrorResponse.of(exception.getStatusCode().value(), "Error",
                        exception.getReason() != null ? exception.getReason() : "Request failed"));
    }

}
