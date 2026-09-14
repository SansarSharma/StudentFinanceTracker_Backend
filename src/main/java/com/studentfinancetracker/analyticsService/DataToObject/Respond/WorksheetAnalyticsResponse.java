package com.studentfinancetracker.analyticsService.DataToObject.Respond;

import com.studentfinancetracker.analyticsService.Enums.TimeGrouping;
import com.studentfinancetracker.analyticsService.Service.WorksheetAnalytics;

import java.math.BigDecimal;
import java.util.List;

/**
 * JSON shape of a worksheet's analytics, returned by both the public and the internal API: the
 * totals, the net balance, the transaction count and the breakdown by period and category.
 *
 * Used by: AnalyticsController, InternalAnalyticsController, AnalyticsDataToObject. chartService
 *          reads it into its own AnalyticsData record.
 * Uses: WorksheetAnalytics, BreakdownEntry.
 */
public record WorksheetAnalyticsResponse(
       Long worksheetId,
       TimeGrouping groupBy,
       BigDecimal totalGain,
       BigDecimal totalExpense,
       BigDecimal totalNetZero,
       BigDecimal netBalance,
       int transactionCount,
       List<BreakdownEntry> breakdown
) {
   public static WorksheetAnalyticsResponse from(WorksheetAnalytics analytics) {
       return new WorksheetAnalyticsResponse(
               analytics.worksheetId(),
               analytics.groupBy(),
               analytics.totalGain(),
               analytics.totalExpense(),
               analytics.totalNetZero(),
               analytics.netBalance(),
               analytics.transactionCount(),
               analytics.breakdown().stream().map(BreakdownEntry::from).toList());
   }
}
