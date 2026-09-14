package com.studentfinancetracker.csvService.Service;

import com.studentfinancetracker.csvService.Client.Transaction.TransactionWriteClient;
import com.studentfinancetracker.csvService.Client.Worksheet.WorksheetClient;
import com.studentfinancetracker.csvService.Client.Worksheet.WorksheetData;
import com.studentfinancetracker.csvService.Exception.CsvValidationException;

import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Imports an uploaded CSV as a new worksheet with one transaction per row. Everything that can be
 * checked is checked before the first write, so a bad file creates nothing.
 *
 * Flow:
 *   1. Reject a blank worksheet name or one longer than 100 characters.
 *   2. Parse and validate the whole file with CsvParser. Any problem stops the import with a 400
 *      that lists the problems.
 *   3. Create a worksheet with source CSV_UPLOAD for the caller through worksheetService.
 *   4. Create one transaction per row through transactionService, owned by the worksheet's owner.
 *   5. Return the new worksheet id and the number of rows imported.
 *
 * Used by: CsvDataToObject.
 * Uses: CsvParser, WorksheetClient, TransactionWriteClient.
 *
 * Notes:
 *   - The writes go to two other services and are not one atomic transaction. If a call fails part
 *     way through the rows, the worksheet exists with only the rows written so far.
 */
@Service
public class CsvImportService {

    private static final int MAX_NAME = 100;

    private final WorksheetClient worksheetClient;
    private final TransactionWriteClient transactionWriteClient;
    private final CsvParser csvParser;

    public CsvImportService(WorksheetClient worksheetClient, TransactionWriteClient transactionWriteClient,
                            CsvParser csvParser) {
        this.worksheetClient = worksheetClient;
        this.transactionWriteClient = transactionWriteClient;
        this.csvParser = csvParser;
    }

    public ImportOutcome importCsv(Long userId, String worksheetName, String csvContent) {
        if (worksheetName == null || worksheetName.isBlank()) {
            throw new CsvValidationException(List.of("worksheet name must not be blank"));
        }
        if (worksheetName.length() > MAX_NAME) {
            throw new CsvValidationException(List.of("worksheet name exceeds " + MAX_NAME + " characters"));
        }

        List<CsvParser.ParsedRow> rows = csvParser.parse(csvContent);

        WorksheetData worksheet = worksheetClient.createCsvUploadWorksheet(userId, worksheetName);
        for (CsvParser.ParsedRow row : rows) {
            transactionWriteClient.createTransaction(
                    worksheet.id(), worksheet.userId(), row.category(), row.type(),
                    row.amount(), row.transactionDate(), row.description());
        }
        return new ImportOutcome(worksheet.id(), rows.size());
    }
}
