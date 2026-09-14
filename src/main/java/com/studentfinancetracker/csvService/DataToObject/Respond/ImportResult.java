package com.studentfinancetracker.csvService.DataToObject.Respond;

import com.studentfinancetracker.csvService.Service.ImportOutcome;

/**
 * JSON shape of a completed import: the new worksheet id, the number of transactions and a readable
 * message.
 *
 * Used by: CsvController, CsvDataToObject.
 * Uses: ImportOutcome.
 */
public record ImportResult(
       Long worksheetId,
       int transactionCount,
       String message
) {
   public static ImportResult from(ImportOutcome outcome) {
       return new ImportResult(
               outcome.worksheetId(),
               outcome.transactionCount(),
               "Imported " + outcome.transactionCount() + " transaction(s) into worksheet " + outcome.worksheetId());
   }
}
