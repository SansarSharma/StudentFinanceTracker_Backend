package com.studentfinancetracker.analyticsService.Client.Transaction;

import com.studentfinancetracker.analyticsService.Enums.TransactionCategory;
import com.studentfinancetracker.analyticsService.Enums.TransactionType;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * The part of transactionService's transaction JSON that analytics needs. The description is left
 * out because it plays no part in the calculation. This is the module's own record; modules share
 * no types.
 *
 * Used by: TransactionRestClient, AnalyticsService.
 * Uses: TransactionCategory, TransactionType.
 */
public record TransactionData(
       Long id,
       Long worksheetId,
       TransactionCategory category,
       TransactionType type,
       BigDecimal amount,
       LocalDate transactionDate
) {
}
