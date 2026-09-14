package com.studentfinancetracker.csvService.Enums;

/**
 * csvService's own copy of the transaction categories. Modules share no types; the names must match
 * transactionService's so exported and imported values agree.
 *
 * Used by: CsvParser, TransactionData, TransactionWriteClient.
 */
public enum TransactionCategory {
   FOOD,
   SCHOOL,
   RENT,
   MISCELLANEOUS
}
