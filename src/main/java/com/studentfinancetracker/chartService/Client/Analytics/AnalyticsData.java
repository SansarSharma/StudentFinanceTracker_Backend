package com.studentfinancetracker.chartService.Client.Analytics;

import java.math.BigDecimal;
import java.util.List;

/**
 * chartService's own record for the analytics JSON. Only the breakdown is used to build charts; the
 * totals are part of the JSON and are carried along unused.
 *
 * Used by: AnalyticsRestClient, ChartService.
 * Uses: AnalyticsBreakdownCell.
 */
public record AnalyticsData(
       Long worksheetId,
       String groupBy,
       BigDecimal totalGain,
       BigDecimal totalExpense,
       BigDecimal totalNetZero,
       BigDecimal netBalance,
       int transactionCount,
       List<AnalyticsBreakdownCell> breakdown
) {
}
