package com.studentfinancetracker.csvService.Exception;

import java.time.LocalDateTime;
import java.util.List;

/**
 * JSON error body returned by csvService. Every module returns the same shape so the frontend
 * parses one format, but each module owns its own copy because modules share no types. For a
 * rejected CSV, details lists the problems row by row.
 *
 * Used by: CsvExceptionHandler.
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
