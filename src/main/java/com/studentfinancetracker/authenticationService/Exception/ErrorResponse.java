package com.studentfinancetracker.authenticationService.Exception;

import java.time.LocalDateTime;
import java.util.List;

/**
 * JSON error body returned by authenticationService. It has the same shape as the other modules'
 * error bodies plus retryAfterSeconds, which is set only on a 429. userService's error body is also
 * read into this record, to pass on the reason a registration was refused.
 *
 * Used by: AuthExceptionHandler, UserRestClient.
 */
public record ErrorResponse(
       LocalDateTime timestamp,
       int status,
       String error,
       String message,
       List<String> details,
       Long retryAfterSeconds
) {
   public static ErrorResponse of(int status, String error, String message) {
       return new ErrorResponse(LocalDateTime.now(), status, error, message, List.of(), null);
   }

   public static ErrorResponse of(int status, String error, String message, List<String> details) {
       return new ErrorResponse(LocalDateTime.now(), status, error, message, details, null);
   }

   public static ErrorResponse rateLimited(String message, long retryAfterSeconds) {
       return new ErrorResponse(LocalDateTime.now(), 429, "Too Many Requests", message, List.of(), retryAfterSeconds);
   }

}
