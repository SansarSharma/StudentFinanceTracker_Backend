package com.studentfinancetracker.chartService.DataToObject.Respond;

import com.studentfinancetracker.chartService.Service.ChartDataset;

import java.math.BigDecimal;
import java.util.List;

/**
 * JSON shape of one dataset of a chart: a label and its values.
 *
 * Used by: ChartDataView.
 * Uses: ChartDataset.
 */
public record ChartDatasetView(
       String label,
       List<BigDecimal> data
) {
   public static ChartDatasetView from(ChartDataset dataset) {
       return new ChartDatasetView(dataset.label(), dataset.data());
   }
}
