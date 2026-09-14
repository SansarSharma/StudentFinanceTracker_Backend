package com.studentfinancetracker.transactionService.Controller.Private;

import com.studentfinancetracker.transactionService.DataToObject.TransactionDataToObject;
import com.studentfinancetracker.transactionService.DataToObject.Request.Private.InternalTransactionRequest;
import com.studentfinancetracker.transactionService.DataToObject.Respond.Private.InternalTransactionResponse;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Service-to-service transaction API, reachable only on the internal port with a valid service
 * token. There is no ownership check here: each calling service checks ownership at its own public
 * entry point.
 *
 * Endpoints:
 *   - GET /internal/transactions?worksheetId=: every transaction of a worksheet. Called by
 *     analyticsService and csvService.
 *   - POST /internal/transactions: create a transaction for a given owner. Called by csvService,
 *     once per imported row.
 *
 * Used by: analyticsService, csvService (over REST).
 * Uses: TransactionDataToObject.
 */
@RestController
@RequestMapping("/internal/transactions")
public class InternalTransactionController {

   private final TransactionDataToObject transactionDataToObject;

   public InternalTransactionController(TransactionDataToObject transactionDataToObject) {
       this.transactionDataToObject = transactionDataToObject;
   }

   @GetMapping
   public ResponseEntity<List<InternalTransactionResponse>> byWorksheet(@RequestParam Long worksheetId) {
       return ResponseEntity.ok(transactionDataToObject.listByWorksheetInternal(worksheetId));
   }

   @PostMapping
   public ResponseEntity<InternalTransactionResponse> create(@Valid @RequestBody InternalTransactionRequest request) {
       return ResponseEntity.ok(transactionDataToObject.createInternal(request));
   }
}
