package com.studentfinancetracker.worksheetService.Controller.Public;

import com.studentfinancetracker.worksheetService.DataToObject.WorksheetDataToObject;
import com.studentfinancetracker.worksheetService.DataToObject.Request.Public.WorksheetRenameRequest;
import com.studentfinancetracker.worksheetService.DataToObject.Request.Public.WorksheetRequest;
import com.studentfinancetracker.worksheetService.DataToObject.Respond.WorksheetResponse;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Public worksheet API for signed-in users (ROLE_USER). The caller id always comes from the JWT,
 * never from the request, so a client cannot act as another user. A worksheet that is not the
 * caller's answers 404.
 *
 * Endpoints:
 *   - POST /worksheets: create a worksheet owned by the caller.
 *   - GET /worksheets: list the caller's worksheets.
 *   - GET /worksheets/{id}: read one.
 *   - PUT /worksheets/{id}: rename.
 *   - DELETE /worksheets/{id}: delete the worksheet and its transactions.
 *
 * Used by: the frontend.
 * Uses: WorksheetDataToObject. Errors are turned into JSON by WorksheetExceptionHandler.
 */
@RestController
@RequestMapping("/worksheets")
public class WorksheetController {

   private final WorksheetDataToObject worksheetDataToObject;

   public WorksheetController(WorksheetDataToObject worksheetDataToObject) {
       this.worksheetDataToObject = worksheetDataToObject;
   }

   @PostMapping
   public ResponseEntity<WorksheetResponse> create(@AuthenticationPrincipal Long userId,
                                                   @Valid @RequestBody WorksheetRequest request) {
       return ResponseEntity.ok(worksheetDataToObject.create(userId, request));
   }

   @GetMapping("/{id}")
   public ResponseEntity<WorksheetResponse> get(@AuthenticationPrincipal Long userId,
                                                @PathVariable Long id) {
       return ResponseEntity.ok(worksheetDataToObject.get(id, userId));
   }

   @GetMapping
   public ResponseEntity<List<WorksheetResponse>> listMine(@AuthenticationPrincipal Long userId) {
       return ResponseEntity.ok(worksheetDataToObject.listByUser(userId));
   }

   @PutMapping("/{id}")
   public ResponseEntity<WorksheetResponse> rename(@AuthenticationPrincipal Long userId,
                                                   @PathVariable Long id,
                                                   @Valid @RequestBody WorksheetRenameRequest request) {
       return ResponseEntity.ok(worksheetDataToObject.rename(id, request, userId));
   }

   @DeleteMapping("/{id}")
   public ResponseEntity<Void> delete(@AuthenticationPrincipal Long userId,
                                      @PathVariable Long id) {
       worksheetDataToObject.delete(id, userId);
       return ResponseEntity.ok().build();
   }
}
