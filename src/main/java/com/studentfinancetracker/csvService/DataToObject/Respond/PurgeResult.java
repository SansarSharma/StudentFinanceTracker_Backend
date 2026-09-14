package com.studentfinancetracker.csvService.DataToObject.Respond;

/**
 * JSON shape of DELETE /internal/csv/stored?userId=: how many stored snapshots were deleted. 0
 * means the user had none, which is still a success.
 *
 * Used by: InternalCsvController, CsvDataToObject. authenticationService reads it into its own
 *          CsvPurgeData record.
 */
public record PurgeResult(
       int deleted
) {
}
