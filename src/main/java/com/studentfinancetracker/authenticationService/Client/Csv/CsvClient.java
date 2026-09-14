package com.studentfinancetracker.authenticationService.Client.Csv;

/**
 * What authenticationService needs from csvService: delete every stored CSV snapshot of a user
 * when that user deletes their account. Answers the number deleted; 0 is a success.
 *
 * Used by: AccountDeletionService. Implemented by CsvRestClient.
 */
public interface CsvClient {

   int purgeStoredByUser(Long userId);

}
