package com.studentfinancetracker.transactionService.DataToObject.Respond.Public;

import com.studentfinancetracker.transactionService.Enums.TransactionCategory;
import com.studentfinancetracker.transactionService.Enums.TransactionType;
import com.studentfinancetracker.transactionService.Model.Transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * JSON shape of a transaction on the public API. It builds itself from the entity with
 * from(Transaction).
 *
 * Used by: TransactionController, TransactionDataToObject.
 * Uses: Transaction.
 */
public record TransactionResponse(
       Long id,
       Long worksheetId,
       TransactionCategory category,
       TransactionType type,
       BigDecimal amount,
       LocalDate transactionDate,
       String description,
       LocalDateTime createdAt,
       LocalDateTime updatedAt
) {
   public static TransactionResponse from(Transaction transaction) {
       return new TransactionResponse(
               transaction.getId(),
               transaction.getWorksheetId(),
               transaction.getCategory(),
               transaction.getType(),
               transaction.getAmount(),
               transaction.getTransactionDate(),
               transaction.getDescription(),
               transaction.getCreatedAt(),
               transaction.getUpdatedAt());
   }
}
