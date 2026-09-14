package com.studentfinancetracker.csvService.Service;

import com.studentfinancetracker.csvService.Client.Transaction.TransactionClient;
import com.studentfinancetracker.csvService.Client.Transaction.TransactionData;

import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Builds the CSV export of a worksheet. It performs no ownership check itself: CsvDataToObject
 * checks ownership before calling it, and CsvSaveService reuses it for snapshots.
 *
 * Flow:
 *   1. Fetch every transaction of the worksheet from transactionService.
 *   2. Write the metadata lines, each starting with '#': a title, the schema version, the worksheet
 *      id, the export time and the number of rows.
 *   3. Write the header row: category,type,amount,transactionDate,description.
 *   4. Write one row per transaction and return the text as a CsvFile named worksheet-{id}.csv.
 *
 * Used by: CsvDataToObject (export), CsvSaveService (save).
 * Uses: TransactionClient.
 *
 * Notes:
 *   - Fields follow RFC 4180: a field containing a comma, a quote or a line break is wrapped in
 *     quotes, and quotes inside it are doubled.
 *   - Protection against CSV injection: a field that starts with =, +, -, @, tab or carriage return
 *     gets a leading single quote, so a spreadsheet shows it as text instead of running it as a
 *     formula.
 *   - A worksheet without transactions still produces a valid file with the metadata and the
 *     header.
 *   - Rows are written in the order transactionService returns them: by transactionDate, then id.
 *     The export relies on that order and does not sort again.
 */
@Service
public class CsvService {

    private static final int SCHEMA_VERSION = 1;
    private static final String HEADER = "category,type,amount,transactionDate,description";

    private final TransactionClient transactionClient;

    public CsvService(TransactionClient transactionClient) {
        this.transactionClient = transactionClient;
    }

    public CsvFile exportWorksheet(Long worksheetId) {
        List<TransactionData> transactions = transactionClient.fetchByWorksheet(worksheetId);

        StringBuilder csv = new StringBuilder();
        csv.append("# StudentFinanceTracker worksheet export\n");
        csv.append("# schemaVersion: ").append(SCHEMA_VERSION).append('\n');
        csv.append("# worksheetId: ").append(worksheetId).append('\n');
        csv.append("# exportedAt: ").append(LocalDateTime.now()).append('\n');
        csv.append("# transactionCount: ").append(transactions.size()).append('\n');
        csv.append(HEADER).append('\n');

        for (TransactionData transaction : transactions) {
            csv.append(escape(transaction.category().name())).append(',')
                    .append(escape(transaction.type().name())).append(',')
                    .append(escape(transaction.amount().toPlainString())).append(',')
                    .append(escape(transaction.transactionDate().toString())).append(',')
                    .append(escape(transaction.description() == null ? "" : transaction.description()))
                    .append('\n');
        }

        return new CsvFile("worksheet-" + worksheetId + ".csv", csv.toString());
    }

    private String escape(String field) {
        String value = field;
        if (!value.isEmpty() && isFormulaTrigger(value.charAt(0))) {
            value = "'" + value;
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    private boolean isFormulaTrigger(char c) {
        return c == '=' || c == '+' || c == '-' || c == '@' || c == '\t' || c == '\r';
    }

}