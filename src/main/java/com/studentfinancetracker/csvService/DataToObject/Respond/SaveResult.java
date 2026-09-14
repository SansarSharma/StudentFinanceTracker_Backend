package com.studentfinancetracker.csvService.DataToObject.Respond;

import com.studentfinancetracker.csvService.Service.SaveOutcome;

/**
 * JSON shape of a completed save: the stored snapshot's id, the worksheet id, the filename and the
 * status SAVED.
 *
 * Used by: CsvController, CsvDataToObject.
 * Uses: SaveOutcome.
 */
public record SaveResult(
       Long storedCsvId,
       Long worksheetId,
       String filename,
       String status
) {
   public static SaveResult from(SaveOutcome outcome) {
       return new SaveResult(outcome.storedCsvId(), outcome.worksheetId(), outcome.filename(), "SAVED");
   }
}
