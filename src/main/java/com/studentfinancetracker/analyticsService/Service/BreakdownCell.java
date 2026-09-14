package com.studentfinancetracker.analyticsService.Service;

import com.studentfinancetracker.analyticsService.Enums.TransactionCategory;

import java.math.BigDecimal;

/**
 * One cell of the analytics breakdown: the gain, expense, net and transaction count of a single
 * combination of period and category.
 *
 * Used by: AnalyticsService (built), WorksheetAnalytics, BreakdownEntry.
 * Uses: TransactionCategory.
 */
public record BreakdownCell(
       String period,
       TransactionCategory category,
       BigDecimal totalGain,
       BigDecimal totalExpense,
       BigDecimal net,
       int count
) {
}
