package com.studentfinancetracker.transactionService.DataToObject;

import com.studentfinancetracker.transactionService.DataToObject.Request.Private.InternalTransactionRequest;
import com.studentfinancetracker.transactionService.DataToObject.Request.Public.TransactionRequest;
import com.studentfinancetracker.transactionService.DataToObject.Request.Public.TransactionUpdateRequest;
import com.studentfinancetracker.transactionService.DataToObject.Respond.Private.InternalTransactionResponse;
import com.studentfinancetracker.transactionService.DataToObject.Respond.Public.TransactionResponse;
import com.studentfinancetracker.transactionService.Model.Transaction;
import com.studentfinancetracker.transactionService.Service.TransactionService;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Sits between the transaction controllers and TransactionService: unpacks request records, calls
 * the service and converts the resulting entity into the public or the internal response record.
 * Public methods pass on the caller id from the token; internal methods pass on the owner id
 * supplied by the calling service.
 *
 * Used by: TransactionController, InternalTransactionController.
 * Uses: TransactionService, TransactionResponse, InternalTransactionResponse.
 */
@Component
public class TransactionDataToObject {

   private final TransactionService transactionService;

   public TransactionDataToObject(TransactionService transactionService) {
       this.transactionService = transactionService;
   }

   public TransactionResponse create(TransactionRequest request, Long callerId) {
       Transaction created = transactionService.create(
               request.worksheetId(), request.category(), request.type(),
               request.amount(), request.transactionDate(), request.description(), callerId);
       return TransactionResponse.from(created);
   }

   public TransactionResponse get(Long id, Long callerId) {
       return TransactionResponse.from(transactionService.getOwned(id, callerId));
   }

   public List<TransactionResponse> listByWorksheet(Long worksheetId, Long callerId) {
       return transactionService.listByWorksheet(worksheetId, callerId).stream()
               .map(TransactionResponse::from)
               .toList();
   }

   public TransactionResponse update(Long id, TransactionUpdateRequest request, Long callerId) {
       Transaction updated = transactionService.update(
               id, request.category(), request.type(),
               request.amount(), request.transactionDate(), request.description(), callerId);
       return TransactionResponse.from(updated);
   }

   public void delete(Long id, Long callerId) {
       transactionService.delete(id, callerId);
   }

   public InternalTransactionResponse createInternal(InternalTransactionRequest request) {
       Transaction created = transactionService.createInternal(
               request.worksheetId(), request.userId(), request.category(), request.type(),
               request.amount(), request.transactionDate(), request.description());
       return InternalTransactionResponse.from(created);
   }

   public List<InternalTransactionResponse> listByWorksheetInternal(Long worksheetId) {
       return transactionService.listByWorksheetInternal(worksheetId).stream()
               .map(InternalTransactionResponse::from)
               .toList();
   }
}
