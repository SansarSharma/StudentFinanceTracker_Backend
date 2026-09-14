package com.studentfinancetracker.analyticsService.Enums;

/**
 * analyticsService's own copy of the transaction types. Modules share no types; the names must
 * match what transactionService sends so the JSON can be read.
 *
 * Used by: TransactionData, AnalyticsService.
 */
public enum TransactionType {
   EXPENSE,
   GAIN,
   NET_ZERO
}
