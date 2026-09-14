package com.studentfinancetracker.chartService.DataToObject.Respond;

import com.studentfinancetracker.chartService.Service.ChartData;

import java.util.List;

/**
 * JSON shape of one chart: the axis labels and the datasets, in the form charting libraries expect.
 *
 * Used by: WorksheetChartsResponse.
 * Uses: ChartData, ChartDatasetView.
 */
public record ChartDataView(
       List<String> labels,
       List<ChartDatasetView> datasets
) {
   public static ChartDataView from(ChartData chartData) {
       return new ChartDataView(
               chartData.labels(),
               chartData.datasets().stream().map(ChartDatasetView::from).toList());
   }
}
