package com.studentfinancetracker.authenticationService.Client.Worksheet;

/**
 * The answer of worksheetService's purge: how many worksheets were deleted. This is the module's
 * own record; modules share no types.
 *
 * Used by: WorksheetRestClient.
 */
public record WorksheetPurgeData(int deleted) {
}
