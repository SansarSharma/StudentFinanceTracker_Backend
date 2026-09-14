package com.studentfinancetracker.chartService.Exception;

/**
 * Charts were requested for a worksheet that does not exist or is not the caller's. Both cases
 * answer 404.
 *
 * Used by: ChartService (thrown), ChartExceptionHandler (mapped to 404).
 */
public class WorksheetAccessException extends RuntimeException {

   public WorksheetAccessException(Long worksheetId) {
       super("Worksheet not found: " + worksheetId);
   }
}
