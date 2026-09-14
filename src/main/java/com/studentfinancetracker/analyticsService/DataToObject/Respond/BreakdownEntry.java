package com.studentfinancetracker.analyticsService.DataToObject.Respond;

import com.studentfinancetracker.analyticsService.Enums.TransactionCategory;
import com.studentfinancetracker.analyticsService.Service.BreakdownCell;

import java.math.BigDecimal;

/**
 * JSON shape of one breakdown cell: a period, a category and that combination's figures.
 *
 * Used by: WorksheetAnalyticsResponse.
 * Uses: BreakdownCell.
 */
public record BreakdownEntry(
       String period,
       TransactionCategory category,
       BigDecimal totalGain,
       BigDecimal totalExpense,
       BigDecimal net,
       int count
) {
   public static BreakdownEntry from(BreakdownCell cell) {
       return new BreakdownEntry(
               cell.period(),
               cell.category(),
               cell.totalGain(),
               cell.totalExpense(),
               cell.net(),
               cell.count());
   }
}
