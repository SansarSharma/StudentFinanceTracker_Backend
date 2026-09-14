package com.studentfinancetracker.csvService.Service;

/**
 * Result of saving a worksheet: the id of the stored snapshot, the worksheet id and the filename.
 *
 * Used by: CsvSaveService (built), SaveResult.
 */
public record SaveOutcome(
       Long storedCsvId,
       Long worksheetId,
       String filename
) {
}
