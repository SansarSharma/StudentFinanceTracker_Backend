package com.studentfinancetracker.transactionService.DataToObject.Respond.Private;

import com.studentfinancetracker.transactionService.Enums.TransactionCategory;
import com.studentfinancetracker.transactionService.Enums.TransactionType;
import com.studentfinancetracker.transactionService.Model.Transaction;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * JSON shape of a transaction on the internal API. It leaves out the timestamps of the public shape
 * but keeps the description, which csvService needs for an export.
 *
 * Used by: InternalTransactionController, TransactionDataToObject. analyticsService and csvService
 *          read it into their own TransactionData records.
 * Uses: Transaction.
 */
public record InternalTransactionResponse(
       Long id,
       Long worksheetId,
       TransactionCategory category,
       TransactionType type,
       BigDecimal amount,
       LocalDate transactionDate,
       String description
) {
   public static InternalTransactionResponse from(Transaction transaction) {
       return new InternalTransactionResponse(
               transaction.getId(),
               transaction.getWorksheetId(),
               transaction.getCategory(),
               transaction.getType(),
               transaction.getAmount(),
               transaction.getTransactionDate(),
               transaction.getDescription());
   }
}
