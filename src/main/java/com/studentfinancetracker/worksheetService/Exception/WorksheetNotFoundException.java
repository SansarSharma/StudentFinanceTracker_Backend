package com.studentfinancetracker.worksheetService.Exception;

/**
 * The worksheet does not exist, or it exists but is not the caller's. Both cases answer 404 so that
 * a caller cannot tell whether someone else's worksheet exists.
 *
 * Used by: WorksheetService (thrown), WorksheetExceptionHandler (mapped to 404).
 */
public class WorksheetNotFoundException extends RuntimeException {

   public WorksheetNotFoundException(Long id) {
       super("Worksheet not found: " + id);
   }
}
