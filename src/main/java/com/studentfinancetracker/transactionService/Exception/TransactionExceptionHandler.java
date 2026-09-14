package com.studentfinancetracker.transactionService.Exception;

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
import org.springframework.web.client.RestClientException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Turns every exception thrown by transactionService controllers into an ErrorResponse with the
 * right status. It is scoped to this module's package, so it never handles another module's errors.
 *
 * Mapping:
 *   - TransactionNotFoundException, WorksheetAccessException: 404.
 *   - InvalidTransactionException, validation failure, unreadable body, bad or missing parameter,
 *     broken reference: 400.
 *   - A failed call to worksheetService: 503. The failure is logged in one line, without a stack
 *     trace, because timeouts and refused connections are expected failure modes.
 *   - Unsupported media type: 415. Unsupported method: 405.
 *   - Anything else: 500 with a generic message. The cause is logged with its stack trace, never
 *     returned.
 *
 * Used by: Spring MVC, for TransactionController and InternalTransactionController.
 * Uses: ErrorResponse.
 */
@RestControllerAdvice(basePackages = "com.studentfinancetracker.transactionService")
public class TransactionExceptionHandler {

   private static final Logger log = LoggerFactory.getLogger(TransactionExceptionHandler.class);

   @ExceptionHandler(Exception.class)
   public ResponseEntity<ErrorResponse> handle(Exception exception) {
       return switch (exception) {
           case TransactionNotFoundException ex            -> createNotFound(ex.getMessage());
           case WorksheetAccessException ex                -> createNotFound(ex.getMessage());
           case MethodArgumentNotValidException ex         -> createValidationError(ex);
           case HttpMessageNotReadableException ex         -> createBadRequest("Malformed or missing request body");
           case MethodArgumentTypeMismatchException ex     -> createBadRequest("Invalid parameter: " + ex.getName());
           case MissingServletRequestParameterException ex -> createBadRequest("Missing required parameter: " + ex.getParameterName());
           case DataIntegrityViolationException ex         -> createBadRequest("Invalid reference (e.g. the worksheetId does not exist)");
           case RestClientException ex                     -> createUpstreamUnavailable(ex);
           case HttpMediaTypeNotSupportedException ex     -> createUnsupportedMediaType();
           case ResponseStatusException ex                -> createFromStatus(ex);
           case HttpRequestMethodNotSupportedException ex -> createMethodNotAllowed(ex);
           case InvalidTransactionException ex -> createBadRequest(ex.getMessage());
           default                                         -> createInternalServerError(exception);
       };
   }

   private ResponseEntity<ErrorResponse> createBadRequest(String message) {
       return ResponseEntity.badRequest().body(ErrorResponse.of(400, "Bad Request", message));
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

   private ResponseEntity<ErrorResponse> createUpstreamUnavailable(RestClientException exception) {
       log.warn("Upstream call failed in transactionService -> 503: {}", exception.toString());
       return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
               .body(ErrorResponse.of(503, "Service Unavailable", "The worksheet service is currently unavailable"));
   }

   private ResponseEntity<ErrorResponse> createInternalServerError(Exception exception) {
       log.error("Unhandled exception in transactionService -> 500", exception);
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
