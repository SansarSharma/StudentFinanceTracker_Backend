package com.studentfinancetracker.authenticationService.Client.Worksheet;

/**
 * What authenticationService needs from worksheetService: delete every worksheet of a user, with
 * their transactions, when that user deletes their account. Answers the number deleted; 0 is a
 * success.
 *
 * Used by: AccountDeletionService. Implemented by WorksheetRestClient.
 */
public interface WorksheetClient {

   int purgeByUser(Long userId);

}
