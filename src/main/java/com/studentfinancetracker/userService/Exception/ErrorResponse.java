package com.studentfinancetracker.userService.Exception;

import java.time.LocalDateTime;
import java.util.List;

/**
 * JSON error body returned by userService. Every module returns the same shape so the frontend
 * parses one format, but each module owns its own copy because modules share no types. details
 * carries the per-field messages of a validation failure and is empty otherwise.
 *
 * Used by: UserExceptionHandler. authenticationService reads the message field when a registration
 *          is refused.
 */
public record ErrorResponse(
       LocalDateTime timestamp,
       int status,
       String error,
       String message,
       List<String> details
) {
   public static ErrorResponse of(int status, String error, String message) {
       return new ErrorResponse(LocalDateTime.now(), status, error, message, List.of());
   }

   public static ErrorResponse of(int status, String error, String message, List<String> details) {
       return new ErrorResponse(LocalDateTime.now(), status, error, message, details);
   }
}
