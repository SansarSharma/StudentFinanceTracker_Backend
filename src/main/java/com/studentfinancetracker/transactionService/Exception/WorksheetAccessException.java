package com.studentfinancetracker.transactionService.Exception;

/**
 * A transaction was to be created in a worksheet that does not exist or is not the caller's. Both
 * cases answer 404.
 *
 * Used by: TransactionService (thrown), TransactionExceptionHandler (mapped to 404).
 */
public class WorksheetAccessException extends RuntimeException {

   public WorksheetAccessException(Long worksheetId) {
       super("Worksheet not found: " + worksheetId);
   }

}
