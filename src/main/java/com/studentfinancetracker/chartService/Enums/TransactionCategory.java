package com.studentfinancetracker.chartService.Enums;

/**
 * chartService's own copy of the transaction categories. Modules share no types; the names must
 * match what analyticsService sends so the JSON can be read. The declaration order is the order in
 * which categories appear in charts.
 *
 * Used by: AnalyticsBreakdownCell, ChartService.
 */
public enum TransactionCategory {
   FOOD,
   SCHOOL,
   RENT,
   MISCELLANEOUS
}
