package com.studentfinancetracker.chartService.DataToObject.Respond;

import com.studentfinancetracker.chartService.Service.WorksheetCharts;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * JSON shape of GET /charts. graphs maps a chart type (pie, bar, line, groupedBar, stackedBar) to a
 * chart that is ready to plot, so the frontend needs no calculation of its own.
 *
 * Used by: ChartController, ChartDataToObject.
 * Uses: WorksheetCharts, ChartDataView.
 */
public record WorksheetChartsResponse(
       Long worksheetId,
       String groupBy,
       Map<String, ChartDataView> graphs
) {
   public static WorksheetChartsResponse from(WorksheetCharts charts) {
       Map<String, ChartDataView> graphs = new LinkedHashMap<>();
       charts.graphs().forEach((type, chartData) -> graphs.put(type, ChartDataView.from(chartData)));
       return new WorksheetChartsResponse(charts.worksheetId(), charts.groupBy(), graphs);
   }
}
