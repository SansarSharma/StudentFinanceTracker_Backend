package com.studentfinancetracker.csvService.DataToObject;

import com.studentfinancetracker.csvService.Client.Worksheet.WorksheetClient;
import com.studentfinancetracker.csvService.Client.Worksheet.WorksheetData;
import com.studentfinancetracker.csvService.DataToObject.Respond.ImportResult;
import com.studentfinancetracker.csvService.DataToObject.Respond.PurgeResult;
import com.studentfinancetracker.csvService.DataToObject.Respond.SaveResult;
import com.studentfinancetracker.csvService.Exception.WorksheetAccessException;
import com.studentfinancetracker.csvService.Service.CsvFile;
import com.studentfinancetracker.csvService.Service.CsvImportService;
import com.studentfinancetracker.csvService.Service.CsvSaveService;
import com.studentfinancetracker.csvService.Service.CsvService;

import org.springframework.stereotype.Component;

/**
 * Sits between CsvController and the three CSV services, and is where ownership is enforced for
 * this module. Export and save first ask worksheetService who owns the worksheet and answer 404
 * unless that is the caller. Import needs no check because it creates a new worksheet for the
 * caller. Keeping the check here, once, lets CsvService stay free of ownership logic so
 * CsvSaveService can reuse it. The purge of a user's stored snapshots comes from the internal API
 * and carries no ownership check: authenticationService calls it for the signed-in user who is
 * deleting their own account.
 *
 * Used by: CsvController, InternalCsvController.
 * Uses: CsvService, CsvImportService, CsvSaveService, WorksheetClient, ImportResult, SaveResult,
 *       PurgeResult.
 */
@Component
public class CsvDataToObject {

   private final CsvService csvService;
   private final CsvImportService csvImportService;
   private final CsvSaveService csvSaveService;
   private final WorksheetClient worksheetClient;

   public CsvDataToObject(CsvService csvService, CsvImportService csvImportService,
                          CsvSaveService csvSaveService, WorksheetClient worksheetClient) {
       this.csvService = csvService;
       this.csvImportService = csvImportService;
       this.csvSaveService = csvSaveService;
       this.worksheetClient = worksheetClient;
   }

   public CsvFile exportWorksheet(Long worksheetId, Long callerId) {
       assertOwner(worksheetId, callerId);
       return csvService.exportWorksheet(worksheetId);
   }

   public ImportResult importCsv(Long userId, String name, String content) {
       return ImportResult.from(csvImportService.importCsv(userId, name, content));
   }

   public SaveResult saveWorksheet(Long worksheetId, Long callerId) {
       assertOwner(worksheetId, callerId);
       return SaveResult.from(csvSaveService.saveWorksheet(worksheetId));
   }

   public PurgeResult purgeStoredByUser(Long userId) {
       return new PurgeResult(csvSaveService.purgeByUser(userId));
   }

   private void assertOwner(Long worksheetId, Long callerId) {
       WorksheetData worksheet = worksheetClient.getWorksheet(worksheetId);
       if (worksheet == null || !worksheet.userId().equals(callerId)) {
           throw new WorksheetAccessException(worksheetId);
       }
   }

}
