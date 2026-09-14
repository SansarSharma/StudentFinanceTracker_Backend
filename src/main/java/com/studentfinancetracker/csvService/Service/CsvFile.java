package com.studentfinancetracker.csvService.Service;

/**
 * A generated CSV: its download filename and its text. The controller sends it as a file download.
 *
 * Used by: CsvService (built), CsvSaveService, CsvDataToObject, CsvController.
 */
public record CsvFile(
       String filename,
       String content
) {
}
