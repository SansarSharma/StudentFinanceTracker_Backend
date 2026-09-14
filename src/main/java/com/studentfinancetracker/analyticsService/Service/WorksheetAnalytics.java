package com.studentfinancetracker.analyticsService.Service;

import com.studentfinancetracker.analyticsService.Enums.TimeGrouping;

import java.math.BigDecimal;
import java.util.List;

/**
 * The computed analytics of one worksheet: the totals, the net balance, the transaction count and
 * the breakdown cells. This is the service's result type; WorksheetAnalyticsResponse is its JSON
 * form.
 *
 * Used by: AnalyticsService (built), AnalyticsDataToObject, WorksheetAnalyticsResponse.
 * Uses: BreakdownCell, TimeGrouping.
 */
public record WorksheetAnalytics(
       Long worksheetId,
       TimeGrouping groupBy,
       BigDecimal totalGain,
       BigDecimal totalExpense,
       BigDecimal totalNetZero,
       BigDecimal netBalance,
       int transactionCount,
       List<BreakdownCell> breakdown
) {
}
