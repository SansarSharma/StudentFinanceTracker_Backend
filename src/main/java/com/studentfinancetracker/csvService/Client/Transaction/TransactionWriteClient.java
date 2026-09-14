package com.studentfinancetracker.csvService.Client.Transaction;

import com.studentfinancetracker.csvService.Enums.TransactionCategory;
import com.studentfinancetracker.csvService.Enums.TransactionType;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * What csvService needs to write to transactionService: create one transaction in a worksheet for a
 * given owner. Used once per row during an import.
 *
 * Used by: CsvImportService. Implemented by TransactionWriteRestClient.
 */
public interface TransactionWriteClient {

   void createTransaction(Long worksheetId, Long userId, TransactionCategory category, TransactionType type,
                          BigDecimal amount, LocalDate transactionDate, String description);

}
