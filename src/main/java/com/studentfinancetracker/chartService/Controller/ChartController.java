package com.studentfinancetracker.chartService.Controller;

import com.studentfinancetracker.chartService.DataToObject.ChartDataToObject;
import com.studentfinancetracker.chartService.DataToObject.Respond.WorksheetChartsResponse;
import com.studentfinancetracker.chartService.Enums.TimeGrouping;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public charts API for signed-in users (ROLE_USER). The caller id comes from the JWT.
 *
 * Endpoints:
 *   - GET /charts?worksheetId=&groupBy=: every chart of a worksheet the caller owns. groupBy is
 *     DAY, WEEK, MONTH (the default), YEAR, FIVE_YEARS or DECADE. A worksheet that is not the
 *     caller's answers 404.
 *
 * Used by: the frontend.
 * Uses: ChartDataToObject. Errors are turned into JSON by ChartExceptionHandler.
 */
@RestController
@RequestMapping("/charts")
public class ChartController {

   private final ChartDataToObject chartDataToObject;

   public ChartController(ChartDataToObject chartDataToObject) {
       this.chartDataToObject = chartDataToObject;
   }

   @GetMapping
   public ResponseEntity<WorksheetChartsResponse> forWorksheet(
           @AuthenticationPrincipal Long userId,
           @RequestParam Long worksheetId,
           @RequestParam(defaultValue = "MONTH") TimeGrouping groupBy) {
       return ResponseEntity.ok(chartDataToObject.forWorksheet(worksheetId, groupBy, userId));
   }
}
