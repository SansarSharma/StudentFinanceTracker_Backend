package com.studentfinancetracker.csvService.Service;

import com.studentfinancetracker.csvService.Client.Worksheet.WorksheetClient;
import com.studentfinancetracker.csvService.Client.Worksheet.WorksheetData;
import com.studentfinancetracker.csvService.Exception.WorksheetAccessException;
import com.studentfinancetracker.csvService.Model.StoredCsv;
import com.studentfinancetracker.csvService.Repository.StoredCsvRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves a worksheet into the system: stores a snapshot of its CSV export and marks the worksheet
 * SAVED. It also removes a user's stored snapshots when the user deletes their account.
 *
 * Flow:
 *   1. Read the worksheet from worksheetService; answer 404 if it no longer exists.
 *   2. Generate the CSV with CsvService.
 *   3. Store the CSV as a StoredCsv row, together with the worksheet id, the owner and the schema
 *      version.
 *   4. Ask worksheetService to mark the worksheet SAVED.
 *   5. Return the id of the stored row and the filename.
 *   6. purgeByUser: delete every snapshot of the given user in one statement and return the number
 *      deleted. A user with no snapshots is not an error: the answer is 0, so the purge can safely
 *      run again.
 *
 * Used by: CsvDataToObject, after it has checked that the caller owns the worksheet (save), or on
 *          behalf of InternalCsvController (purge).
 * Uses: CsvService, WorksheetClient, StoredCsvRepository.
 *
 * Notes:
 *   - saveWorksheet is deliberately not transactional: there is a single database write, and the
 *     REST calls must not run while a database connection is held. purgeByUser makes no REST call
 *     and runs in its own short transaction.
 *   - The steps span two services and are not atomic. If marking the worksheet fails, the snapshot
 *     is already stored while the worksheet stays DRAFT, and saving again stores a second snapshot.
 */
@Service
public class CsvSaveService {

   private static final int SCHEMA_VERSION = 1;

   private final CsvService csvService;
   private final WorksheetClient worksheetClient;
   private final StoredCsvRepository storedCsvRepository;

   public CsvSaveService(CsvService csvService, WorksheetClient worksheetClient,
                         StoredCsvRepository storedCsvRepository) {
       this.csvService = csvService;
       this.worksheetClient = worksheetClient;
       this.storedCsvRepository = storedCsvRepository;
   }

   public SaveOutcome saveWorksheet(Long worksheetId) {
       WorksheetData worksheet = worksheetClient.getWorksheet(worksheetId);
       if (worksheet == null) {
           throw new WorksheetAccessException(worksheetId);
       }
       CsvFile file = csvService.exportWorksheet(worksheetId);

       StoredCsv stored = storedCsvRepository.save(
               new StoredCsv(worksheetId, worksheet.userId(), file.filename(), file.content(), SCHEMA_VERSION));

       worksheetClient.markSaved(worksheetId);
       return new SaveOutcome(stored.getId(), worksheetId, file.filename());
   }

   @Transactional
   public int purgeByUser(Long userId) {
       return storedCsvRepository.purgeByUserId(userId);
   }

}
