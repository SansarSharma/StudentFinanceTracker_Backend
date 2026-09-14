package com.studentfinancetracker.csvService.Client.Transaction;

import com.studentfinancetracker.csvService.Enums.TransactionCategory;
import com.studentfinancetracker.csvService.Enums.TransactionType;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * csvService's own record for transactionService's transaction JSON. It includes the description,
 * which an export needs. Modules share no types.
 *
 * Used by: TransactionRestClient, CsvService.
 * Uses: TransactionCategory, TransactionType.
 */
public record TransactionData(
       Long id,
       Long worksheetId,
       TransactionCategory category,
       TransactionType type,
       BigDecimal amount,
       LocalDate transactionDate,
       String description
) {
}
