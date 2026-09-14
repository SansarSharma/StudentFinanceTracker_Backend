package com.studentfinancetracker.transactionService.Client;

/**
 * The one question transactionService asks worksheetService: who owns this worksheet? Answers the
 * owner's user id, or null when the worksheet does not exist.
 *
 * Used by: TransactionService. Implemented by WorksheetRestClient.
 */
public interface WorksheetClient {

   Long ownerOf(Long worksheetId);

}
