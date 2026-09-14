package com.studentfinancetracker.analyticsService.Controller.Private;

import com.studentfinancetracker.analyticsService.DataToObject.AnalyticsDataToObject;
import com.studentfinancetracker.analyticsService.DataToObject.Respond.WorksheetAnalyticsResponse;
import com.studentfinancetracker.analyticsService.Enums.TimeGrouping;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service analytics API, reachable only on the internal port with a valid service token.
 * There is no ownership check here: chartService checks ownership at its own public entry point.
 *
 * Endpoints:
 *   - GET /internal/analytics?worksheetId=&groupBy=: the same result as the public endpoint.
 *
 * Used by: chartService (over REST).
 * Uses: AnalyticsDataToObject.
 */
@RestController
@RequestMapping("/internal/analytics")
public class InternalAnalyticsController {

   private final AnalyticsDataToObject analyticsDataToObject;

   public InternalAnalyticsController(AnalyticsDataToObject analyticsDataToObject) {
       this.analyticsDataToObject = analyticsDataToObject;
   }

   @GetMapping
   public ResponseEntity<WorksheetAnalyticsResponse> forWorksheet(
           @RequestParam Long worksheetId,
           @RequestParam(defaultValue = "MONTH") TimeGrouping groupBy) {
       return ResponseEntity.ok(analyticsDataToObject.forWorksheetInternal(worksheetId, groupBy));
   }
}
