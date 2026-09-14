package com.studentfinancetracker.csvService.Enums;

/**
 * csvService's own copy of the transaction types. Modules share no types; the names must match
 * transactionService's so exported and imported values agree.
 *
 * Used by: CsvParser, TransactionData, TransactionWriteClient.
 */
public enum TransactionType {
   EXPENSE,
   GAIN,
   NET_ZERO
}
