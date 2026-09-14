package com.studentfinancetracker.analyticsService.Controller.Public;

import com.studentfinancetracker.analyticsService.DataToObject.AnalyticsDataToObject;
import com.studentfinancetracker.analyticsService.DataToObject.Respond.WorksheetAnalyticsResponse;
import com.studentfinancetracker.analyticsService.Enums.TimeGrouping;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public analytics API for signed-in users (ROLE_USER). The caller id comes from the JWT.
 *
 * Endpoints:
 *   - GET /analytics?worksheetId=&groupBy=: totals and breakdown of a worksheet the caller owns.
 *     groupBy is DAY, WEEK, MONTH (the default), YEAR, FIVE_YEARS or DECADE. A worksheet that is
 *     not the caller's answers 404.
 *
 * Used by: the frontend.
 * Uses: AnalyticsDataToObject. Errors are turned into JSON by AnalyticsExceptionHandler.
 */
@RestController
@RequestMapping("/analytics")
public class AnalyticsController {

   private final AnalyticsDataToObject analyticsDataToObject;

   public AnalyticsController(AnalyticsDataToObject analyticsDataToObject) {
       this.analyticsDataToObject = analyticsDataToObject;
   }

   @GetMapping
   public ResponseEntity<WorksheetAnalyticsResponse> forWorksheet(
           @AuthenticationPrincipal Long userId,
           @RequestParam Long worksheetId,
           @RequestParam(defaultValue = "MONTH") TimeGrouping groupBy) {
       return ResponseEntity.ok(analyticsDataToObject.forWorksheet(worksheetId, groupBy, userId));
   }
}
