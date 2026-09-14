package com.studentfinancetracker.analyticsService.Enums;

/**
 * analyticsService's own copy of the transaction categories. Modules share no types; the names must
 * match what transactionService sends so the JSON can be read.
 *
 * Used by: TransactionData, BreakdownCell, BreakdownEntry, AnalyticsService.
 */
public enum TransactionCategory {
   FOOD,
   SCHOOL,
   RENT,
   MISCELLANEOUS
}
