package com.studentfinancetracker.userService.Exception;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Turns every exception thrown by userService controllers into an ErrorResponse with the right
 * status. It is scoped to this module's package, so it never handles another module's errors.
 *
 * Mapping:
 *   - InvalidCredentialsException: 401.
 *   - UserNotFoundException: 404.
 *   - AccountDeletedException: 409.
 *   - Username taken, invalid username, a state that cannot be set directly, validation failure,
 *     unreadable body, bad or missing parameter: 400. A unique-index violation from two
 *     registrations racing is also reported as a taken username.
 *   - Reserved username: 400 with the message "That username is reserved." and the same text as a
 *     field detail on username, in the shape of a validation error.
 *   - Unsupported media type: 415. Unsupported method: 405.
 *   - Anything else: 500 with a generic message. The cause is logged with its stack trace, never
 *     returned.
 *
 * Used by: Spring MVC, for UserController and InternalUserController.
 * Uses: ErrorResponse.
 */
@RestControllerAdvice(basePackages = "com.studentfinancetracker.userService")
public class UserExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(UserExceptionHandler.class);

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handle(Exception exception) {
        return switch (exception) {
            case UsernameAlreadyTakenException ex           -> createBadRequest(ex.getMessage());
            case UserNotFoundException ex                   -> createNotFound(ex.getMessage());
            case InvalidCredentialsException ex             -> createUnauthorized(ex.getMessage());
            case MethodArgumentNotValidException ex         -> createValidationError(ex);
            case HttpMessageNotReadableException ex         -> createBadRequest("Malformed or missing request body");
            case MethodArgumentTypeMismatchException ex     -> createBadRequest("Invalid parameter: " + ex.getName());
            case MissingServletRequestParameterException ex -> createBadRequest("Missing required parameter: " + ex.getParameterName());
            case DataIntegrityViolationException ex         -> createBadRequest("Username already taken");
            case InvalidUsernameException ex                -> createBadRequest(ex.getMessage());
            case ReservedUsernameException ex               -> createFieldError("username", ex.getMessage());
            case InvalidAccountStateException ex            -> createBadRequest(ex.getMessage());
            case AccountDeletedException ex                 -> createConflict(ex.getMessage());
            case HttpMediaTypeNotSupportedException ex     -> createUnsupportedMediaType();
            case HttpRequestMethodNotSupportedException ex -> createMethodNotAllowed(ex);
            case ResponseStatusException ex                -> createFromStatus(ex);
            default                                         -> createInternalServerError(exception);
        };
    }

    private ResponseEntity<ErrorResponse> createBadRequest(String message) {
        return ResponseEntity.badRequest().body(ErrorResponse.of(400, "Bad Request", message));
    }

    private ResponseEntity<ErrorResponse> createFieldError(String field, String message) {
        return ResponseEntity.badRequest()
                .body(ErrorResponse.of(400, "Bad Request", message, List.of(field + ": " + message)));
    }

    private ResponseEntity<ErrorResponse> createConflict(String message) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ErrorResponse.of(409, "Conflict", message));
    }

    private ResponseEntity<ErrorResponse> createUnauthorized(String message) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ErrorResponse.of(401, "Unauthorized", message));
    }

    private ResponseEntity<ErrorResponse> createNotFound(String message) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ErrorResponse.of(404, "Not Found", message));
    }

    private ResponseEntity<ErrorResponse> createValidationError(MethodArgumentNotValidException exception) {
        List<String> details = exception.getBindingResult().getFieldErrors().stream()
                .map(fieldError -> fieldError.getField() + ": " + fieldError.getDefaultMessage())
                .toList();
        return ResponseEntity.badRequest().body(ErrorResponse.of(400, "Bad Request", "Validation failed", details));
    }

    private ResponseEntity<ErrorResponse> createInternalServerError(Exception exception) {
        log.error("Unhandled exception in userService -> 500", exception);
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
