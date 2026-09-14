package com.studentfinancetracker.csvService.Controller.Public;

import com.studentfinancetracker.csvService.DataToObject.CsvDataToObject;
import com.studentfinancetracker.csvService.DataToObject.Respond.ImportResult;
import com.studentfinancetracker.csvService.DataToObject.Respond.SaveResult;
import com.studentfinancetracker.csvService.Exception.CsvValidationException;
import com.studentfinancetracker.csvService.Service.CsvFile;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Public CSV API for signed-in users (ROLE_USER). The caller id comes from the JWT.
 *
 * Endpoints:
 *   - GET /csv/export?worksheetId=: download a worksheet the caller owns as a CSV file (text/csv,
 *     with a Content-Disposition filename).
 *   - POST /csv/import: upload a CSV as multipart form data (part 'file', optional parameter
 *     'name') and create a new worksheet from it, owned by the caller. The upload is read as UTF-8.
 *   - POST /csv/save?worksheetId=: store a snapshot of a worksheet the caller owns and mark it
 *     SAVED.
 *
 * Used by: the frontend.
 * Uses: CsvDataToObject. Errors are turned into JSON by CsvExceptionHandler.
 */
@RestController
@RequestMapping("/csv")
public class CsvController {

   private final CsvDataToObject csvDataToObject;

   public CsvController(CsvDataToObject csvDataToObject) {
       this.csvDataToObject = csvDataToObject;
   }

   @GetMapping("/export")
   public ResponseEntity<String> export(@AuthenticationPrincipal Long userId,
                                        @RequestParam Long worksheetId) {
       CsvFile file = csvDataToObject.exportWorksheet(worksheetId, userId);
       return ResponseEntity.ok()
               .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file.filename() + "\"")
               .contentType(MediaType.parseMediaType("text/csv"))
               .body(file.content());
   }

   @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
   public ResponseEntity<ImportResult> importCsv(@AuthenticationPrincipal Long userId,
                                                 @RequestPart("file") MultipartFile file,
                                                 @RequestParam(defaultValue = "Imported worksheet") String name) {
       String content;
       try {
           content = new String(file.getBytes(), StandardCharsets.UTF_8);
       } catch (IOException e) {
           throw new CsvValidationException(List.of("could not read the uploaded file"));
       }
       return ResponseEntity.ok(csvDataToObject.importCsv(userId, name, content));
   }

   @PostMapping("/save")
   public ResponseEntity<SaveResult> save(@AuthenticationPrincipal Long userId,
                                          @RequestParam Long worksheetId) {
       return ResponseEntity.ok(csvDataToObject.saveWorksheet(worksheetId, userId));
   }

}
