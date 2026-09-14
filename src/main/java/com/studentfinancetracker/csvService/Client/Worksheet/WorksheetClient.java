package com.studentfinancetracker.csvService.Client.Worksheet;

/**
 * What csvService needs from worksheetService: read a worksheet (null when it does not exist),
 * create a worksheet with source CSV_UPLOAD, and mark a worksheet SAVED.
 *
 * Used by: CsvDataToObject, CsvImportService, CsvSaveService. Implemented by WorksheetRestClient.
 */
public interface WorksheetClient {

   WorksheetData getWorksheet(Long id);

   WorksheetData createCsvUploadWorksheet(Long userId, String name);

   void markSaved(Long worksheetId);
}
