package com.studentfinancetracker.analyticsService.Enums;

/**
 * The size of the time periods in the breakdown, chosen with the groupBy request parameter.
 *
 * Used by: AnalyticsController, InternalAnalyticsController, AnalyticsService, WorksheetAnalytics.
 *
 * Notes:
 *   - chartService keeps its own copy and forwards the value by name; the names must stay
 *     identical.
 */
public enum TimeGrouping {
   DAY,
   WEEK,
   MONTH,
   YEAR,
   FIVE_YEARS,
   DECADE
}
