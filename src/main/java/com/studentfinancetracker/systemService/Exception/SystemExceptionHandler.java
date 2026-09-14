package com.studentfinancetracker.systemService.Exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Turns every exception thrown by systemService controllers into an ErrorResponse with the right
 * status. It is scoped to this module's package, so it never handles another module's errors.
 *
 * Mapping:
 *   - Validation failure or unreadable body: 400.
 *   - Anything else: 500 with a generic message. The cause is logged with its stack trace, never
 *     returned.
 *
 * Used by: Spring MVC, for InternalEventController.
 * Uses: ErrorResponse.
 */
@RestControllerAdvice(basePackages = "com.studentfinancetracker.systemService")
public class SystemExceptionHandler {

   private static final Logger log = LoggerFactory.getLogger(SystemExceptionHandler.class);

   @ExceptionHandler(Exception.class)
   public ResponseEntity<ErrorResponse> handle(Exception exception) {
       return switch (exception) {
           case MethodArgumentNotValidException ex -> createValidationError(ex);
           case HttpMessageNotReadableException ex -> createBadRequest("Malformed or missing request body");
           case ResponseStatusException ex                -> createFromStatus(ex);
           default                                 -> createInternalServerError(exception);
       };
   }

   private ResponseEntity<ErrorResponse> createBadRequest(String message) {
       return ResponseEntity.badRequest().body(ErrorResponse.of(400, "Bad Request", message));
   }

   private ResponseEntity<ErrorResponse> createValidationError(MethodArgumentNotValidException exception) {
       List<String> details = exception.getBindingResult().getFieldErrors().stream()
               .map(fieldError -> fieldError.getField() + ": " + fieldError.getDefaultMessage())
               .toList();
       return ResponseEntity.badRequest().body(ErrorResponse.of(400, "Bad Request", "Validation failed", details));
   }


   private ResponseEntity<ErrorResponse> createInternalServerError(Exception exception) {
       log.error("Unhandled exception in systemService -> 500", exception);
       return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
               .body(ErrorResponse.of(500, "Internal Server Error", "An unexpected error occurred"));
   }

   private ResponseEntity<ErrorResponse> createFromStatus(ResponseStatusException exception) {
       return ResponseEntity.status(exception.getStatusCode())
               .body(ErrorResponse.of(exception.getStatusCode().value(), "Error",
                       exception.getReason() != null ? exception.getReason() : "Request failed"));
   }

}
