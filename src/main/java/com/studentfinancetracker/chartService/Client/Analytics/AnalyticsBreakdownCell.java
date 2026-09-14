package com.studentfinancetracker.chartService.Client.Analytics;

import com.studentfinancetracker.chartService.Enums.TransactionCategory;

import java.math.BigDecimal;

/**
 * chartService's own record for one breakdown cell of the analytics JSON: a period, a category and
 * that combination's gain, expense, net and count.
 *
 * Used by: AnalyticsData, ChartService.
 * Uses: TransactionCategory.
 */
public record AnalyticsBreakdownCell(
       String period,
       TransactionCategory category,
       BigDecimal totalGain,
       BigDecimal totalExpense,
       BigDecimal net,
       int count
) {
}
