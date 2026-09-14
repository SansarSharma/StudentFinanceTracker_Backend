package com.studentfinancetracker.chartService.Service;

import java.util.List;

/**
 * One chart, ready to plot: the labels of the shared axis and one or more datasets. Pie, bar and
 * line charts have one dataset; grouped and stacked bars have one per category.
 *
 * Used by: ChartService (built), WorksheetCharts, ChartDataView.
 * Uses: ChartDataset.
 */
public record ChartData(
       List<String> labels,
       List<ChartDataset> datasets
) {
}
