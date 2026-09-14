package com.studentfinancetracker.chartService.Service;

import java.util.Map;

/**
 * Every chart of one worksheet, keyed by chart type: pie, bar, line, groupedBar and stackedBar.
 * This is the service's result type; WorksheetChartsResponse is its JSON form.
 *
 * Used by: ChartService (built), ChartDataToObject, WorksheetChartsResponse.
 * Uses: ChartData.
 */
public record WorksheetCharts(
       Long worksheetId,
       String groupBy,
       Map<String, ChartData> graphs
) {
}
