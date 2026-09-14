package com.studentfinancetracker.transactionService.Exception;

/**
 * A transaction field is outside its allowed range: the date window, or the size of the amount.
 *
 * Used by: TransactionService (thrown), TransactionExceptionHandler (mapped to 400).
 */
public class InvalidTransactionException extends RuntimeException {

   public InvalidTransactionException(String message) {
       super(message);
   }

}
