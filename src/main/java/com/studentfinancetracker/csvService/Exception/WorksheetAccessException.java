package com.studentfinancetracker.csvService.Exception;

/**
 * An export or save was requested for a worksheet that does not exist or is not the caller's. Both
 * cases answer 404 so that a caller cannot tell whether someone else's worksheet exists.
 *
 * Used by: CsvDataToObject, CsvSaveService (thrown), CsvExceptionHandler (mapped to 404).
 */
public class WorksheetAccessException extends RuntimeException {

   public WorksheetAccessException(Long worksheetId) {
       super("Worksheet not found: " + worksheetId);
   }

}
