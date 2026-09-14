package com.studentfinancetracker.transactionService.Enums;

/**
 * The direction of a transaction: EXPENSE, GAIN or NET_ZERO. The amount is stored as a non-negative
 * magnitude and this type gives it its meaning. Mirrors the chk_transactions_type database
 * constraint.
 *
 * Used by: Transaction, the request and response records of this module.
 *
 * Notes:
 *   - analyticsService and csvService each keep their own copy; the names must stay identical.
 */
public enum TransactionType {
   EXPENSE,
   GAIN,
   NET_ZERO
}
