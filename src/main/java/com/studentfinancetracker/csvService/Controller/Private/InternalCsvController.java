package com.studentfinancetracker.csvService.Controller.Private;

import com.studentfinancetracker.csvService.DataToObject.CsvDataToObject;
import com.studentfinancetracker.csvService.DataToObject.Respond.PurgeResult;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service CSV API, reachable only on the internal port with a valid service token. There
 * is no ownership check here: the caller has already established whose data this is.
 *
 * Endpoints:
 *   - DELETE /internal/csv/stored?userId=: delete every stored snapshot of a user and answer the
 *     number deleted (0 is a success). Called by authenticationService when the user deletes their
 *     account.
 *
 * Used by: authenticationService (over REST).
 * Uses: CsvDataToObject. Errors are turned into JSON by CsvExceptionHandler.
 */
@RestController
@RequestMapping("/internal/csv")
public class InternalCsvController {

   private final CsvDataToObject csvDataToObject;

   public InternalCsvController(CsvDataToObject csvDataToObject) {
       this.csvDataToObject = csvDataToObject;
   }

   @DeleteMapping("/stored")
   public ResponseEntity<PurgeResult> purgeStored(@RequestParam Long userId) {
       return ResponseEntity.ok(csvDataToObject.purgeStoredByUser(userId));
   }

}
