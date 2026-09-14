package com.studentfinancetracker.transactionService.Controller.Public;

import com.studentfinancetracker.transactionService.DataToObject.TransactionDataToObject;
import com.studentfinancetracker.transactionService.DataToObject.Request.Public.TransactionRequest;
import com.studentfinancetracker.transactionService.DataToObject.Request.Public.TransactionUpdateRequest;
import com.studentfinancetracker.transactionService.DataToObject.Respond.Public.TransactionResponse;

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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Public transaction API for signed-in users (ROLE_USER). The caller id always comes from the JWT.
 * Transactions and worksheets that are not the caller's answer 404.
 *
 * Endpoints:
 *   - POST /transactions: add a transaction to a worksheet the caller owns.
 *   - GET /transactions?worksheetId=: list the caller's transactions in a worksheet.
 *   - GET /transactions/{id}: read one.
 *   - PUT /transactions/{id}: replace its category, type, amount, date and description.
 *   - DELETE /transactions/{id}: delete it.
 *
 * Used by: the frontend.
 * Uses: TransactionDataToObject. Errors are turned into JSON by TransactionExceptionHandler.
 */
@RestController
@RequestMapping("/transactions")
public class TransactionController {

   private final TransactionDataToObject transactionDataToObject;

   public TransactionController(TransactionDataToObject transactionDataToObject) {
       this.transactionDataToObject = transactionDataToObject;
   }

   @PostMapping
   public ResponseEntity<TransactionResponse> create(@AuthenticationPrincipal Long userId,
                                                     @Valid @RequestBody TransactionRequest request) {
       return ResponseEntity.ok(transactionDataToObject.create(request, userId));
   }

   @GetMapping("/{id}")
   public ResponseEntity<TransactionResponse> get(@AuthenticationPrincipal Long userId,
                                                  @PathVariable Long id) {
       return ResponseEntity.ok(transactionDataToObject.get(id, userId));
   }

   @GetMapping
   public ResponseEntity<List<TransactionResponse>> listByWorksheet(@AuthenticationPrincipal Long userId,
                                                                    @RequestParam Long worksheetId) {
       return ResponseEntity.ok(transactionDataToObject.listByWorksheet(worksheetId, userId));
   }

   @PutMapping("/{id}")
   public ResponseEntity<TransactionResponse> update(@AuthenticationPrincipal Long userId,
                                                     @PathVariable Long id,
                                                     @Valid @RequestBody TransactionUpdateRequest request) {
       return ResponseEntity.ok(transactionDataToObject.update(id, request, userId));
   }

   @DeleteMapping("/{id}")
   public ResponseEntity<Void> delete(@AuthenticationPrincipal Long userId,
                                      @PathVariable Long id) {
       transactionDataToObject.delete(id, userId);
       return ResponseEntity.ok().build();
   }
}
