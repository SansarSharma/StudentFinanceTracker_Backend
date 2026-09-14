package com.studentfinancetracker.worksheetService.DataToObject.Respond;

/**
 * JSON shape of DELETE /internal/worksheets?userId=: how many worksheets were deleted. 0 means the
 * user had none left, which is still a success.
 *
 * Used by: InternalWorksheetController, WorksheetDataToObject. authenticationService reads it into
 *          its own WorksheetPurgeData record.
 */
public record WorksheetPurgeResponse(
        int deleted
) {
}
