package com.studentfinancetracker.transactionService.Enums;

/**
 * What a transaction was for. Mirrors the chk_transactions_category database constraint.
 *
 * Used by: Transaction, the request and response records of this module.
 *
 * Notes:
 *   - Modules share no types, so analyticsService, chartService and csvService each keep their own
 *     copy of this enum. Adding a value means adding it to every copy; a module that receives a
 *     value it does not know fails to read the JSON and answers 503.
 */
public enum TransactionCategory {
   FOOD,
   SCHOOL,
   RENT,
   MISCELLANEOUS
}
