package com.studentfinancetracker.analyticsService.DataToObject;

import com.studentfinancetracker.analyticsService.DataToObject.Respond.WorksheetAnalyticsResponse;
import com.studentfinancetracker.analyticsService.Enums.TimeGrouping;
import com.studentfinancetracker.analyticsService.Service.AnalyticsService;
import org.springframework.stereotype.Component;

/**
 * Sits between the analytics controllers and AnalyticsService. The public method checks that the
 * caller owns the worksheet before anything is computed; the internal method skips the check
 * because chartService has already made it. Both convert the result into a
 * WorksheetAnalyticsResponse.
 *
 * Used by: AnalyticsController, InternalAnalyticsController.
 * Uses: AnalyticsService, WorksheetAnalyticsResponse.
 */
@Component
public class AnalyticsDataToObject {

   private final AnalyticsService analyticsService;

   public AnalyticsDataToObject(AnalyticsService analyticsService) {
       this.analyticsService = analyticsService;
   }

   public WorksheetAnalyticsResponse forWorksheet(Long worksheetId, TimeGrouping groupBy, Long callerId) {
       analyticsService.assertOwnership(worksheetId, callerId);
       return WorksheetAnalyticsResponse.from(analyticsService.forWorksheet(worksheetId, groupBy));
   }

   public WorksheetAnalyticsResponse forWorksheetInternal(Long worksheetId, TimeGrouping groupBy) {
       return WorksheetAnalyticsResponse.from(analyticsService.forWorksheet(worksheetId, groupBy));
   }
}
