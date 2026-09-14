package com.studentfinancetracker.chartService.Client.Analytics;

import com.studentfinancetracker.chartService.Enums.TimeGrouping;

/**
 * What chartService needs from analyticsService: the analytics of a worksheet for a given grouping.
 *
 * Used by: ChartService. Implemented by AnalyticsRestClient.
 */
public interface AnalyticsClient {

   AnalyticsData fetchAnalytics(Long worksheetId, TimeGrouping groupBy);

}
