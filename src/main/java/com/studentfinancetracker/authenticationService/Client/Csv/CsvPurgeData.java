package com.studentfinancetracker.authenticationService.Client.Csv;

/**
 * The answer of csvService's purge: how many stored snapshots were deleted. This is the module's
 * own record; modules share no types.
 *
 * Used by: CsvRestClient.
 */
public record CsvPurgeData(int deleted) {
}
