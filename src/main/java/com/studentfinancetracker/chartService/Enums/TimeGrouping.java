package com.studentfinancetracker.chartService.Enums;

/**
 * chartService's own copy of the grouping options. The value arrives as the groupBy parameter of
 * /charts and is forwarded to analyticsService by name, so the names must match analyticsService's
 * enum.
 *
 * Used by: ChartController, ChartDataToObject, ChartService, AnalyticsClient.
 */
public enum TimeGrouping {
   DAY,
   WEEK,
   MONTH,
   YEAR,
   FIVE_YEARS,
   DECADE
}
