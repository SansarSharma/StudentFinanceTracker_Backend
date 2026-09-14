package com.studentfinancetracker.transactionService.Exception;

/**
 * The transaction does not exist, or it exists but is not the caller's. Both cases answer 404 so
 * that a caller cannot tell whether someone else's transaction exists.
 *
 * Used by: TransactionService (thrown), TransactionExceptionHandler (mapped to 404).
 */
public class TransactionNotFoundException extends RuntimeException {

   public TransactionNotFoundException(Long id) {
       super("Transaction not found: " + id);
   }

}
