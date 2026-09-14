package com.studentfinancetracker.csvService.Client.Worksheet;

/**
 * csvService's own record for worksheetService's worksheet JSON, holding only the fields this
 * module reads. Status and source are kept as plain text because csvService never interprets them.
 *
 * Used by: WorksheetRestClient, CsvDataToObject, CsvImportService, CsvSaveService.
 */
public record WorksheetData(
       Long id,
       Long userId,
       String name,
       String status,
       String source
) {
}
