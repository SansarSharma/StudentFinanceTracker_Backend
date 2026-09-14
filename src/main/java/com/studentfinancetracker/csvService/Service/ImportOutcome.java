package com.studentfinancetracker.csvService.Service;

/**
 * Result of a CSV import: the worksheet that was created and how many transactions were written to
 * it.
 *
 * Used by: CsvImportService (built), ImportResult.
 */
public record ImportOutcome(
       Long worksheetId,
       int transactionCount
) {
}
