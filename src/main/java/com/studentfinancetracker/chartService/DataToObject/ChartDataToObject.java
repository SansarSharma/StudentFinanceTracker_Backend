package com.studentfinancetracker.chartService.DataToObject;

import com.studentfinancetracker.chartService.DataToObject.Respond.WorksheetChartsResponse;
import com.studentfinancetracker.chartService.Enums.TimeGrouping;
import com.studentfinancetracker.chartService.Service.ChartService;

import org.springframework.stereotype.Component;

/**
 * Sits between ChartController and ChartService. It checks that the caller owns the worksheet
 * before any chart is built, then converts the result into a WorksheetChartsResponse.
 *
 * Used by: ChartController.
 * Uses: ChartService, WorksheetChartsResponse.
 */
@Component
public class ChartDataToObject {

   private final ChartService chartService;

   public ChartDataToObject(ChartService chartService) {
       this.chartService = chartService;
   }

   public WorksheetChartsResponse forWorksheet(Long worksheetId, TimeGrouping groupBy, Long callerId) {
       chartService.assertOwnership(worksheetId, callerId);
       return WorksheetChartsResponse.from(chartService.forWorksheet(worksheetId, groupBy));
   }
}
