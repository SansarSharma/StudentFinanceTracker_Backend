package com.studentfinancetracker.chartService.Service;

import java.math.BigDecimal;
import java.util.List;

/**
 * One named series of values. The values line up by position with the labels of the ChartData it
 * belongs to.
 *
 * Used by: ChartService (built), ChartData, ChartDatasetView.
 */
public record ChartDataset(
       String label,
       List<BigDecimal> data
) {
}
