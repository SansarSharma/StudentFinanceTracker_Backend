package com.studentfinancetracker.analyticsService.Service;

import com.studentfinancetracker.analyticsService.Client.Transaction.TransactionClient;
import com.studentfinancetracker.analyticsService.Client.Transaction.TransactionData;
import com.studentfinancetracker.analyticsService.Client.Worksheet.WorksheetClient;
import com.studentfinancetracker.analyticsService.Enums.TimeGrouping;
import com.studentfinancetracker.analyticsService.Enums.TransactionCategory;
import com.studentfinancetracker.analyticsService.Enums.TransactionType;
import com.studentfinancetracker.analyticsService.Exception.WorksheetAccessException;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * The one place where financial figures are calculated. For one worksheet it produces the totals
 * and a breakdown by time period and category. Nothing is stored: every call recomputes from the
 * worksheet's current transactions.
 *
 * Flow:
 *   1. assertOwnership: ask worksheetService who owns the worksheet and answer 404 unless that is
 *      the caller. Only the public entry calls this; chartService uses the internal entry after
 *      doing its own check.
 *   2. forWorksheet: fetch every transaction of the worksheet from transactionService.
 *   3. Add up the amounts per type: total gain, total expense and total net-zero. The net balance
 *      is gain minus expense; net-zero entries do not affect it.
 *   4. Group the transactions by period, then by category. Each group becomes one breakdown cell
 *      with its gain, expense, net and number of transactions. Cells are ordered by period, then by
 *      category.
 *   5. Round every figure to 2 decimals.
 *
 * Used by: AnalyticsDataToObject, on behalf of AnalyticsController and InternalAnalyticsController.
 * Uses: TransactionClient, WorksheetClient.
 *
 * Notes:
 *   - Period labels by grouping: DAY 2026-02-14, WEEK 2026-W07 (ISO week), MONTH 2026-02, YEAR
 *     2026, FIVE_YEARS 2025-2029, DECADE 2020-2029. The labels sort correctly as plain text.
 */
@Service
public class AnalyticsService {

   private static final int MONEY_SCALE = 2;

   private final TransactionClient transactionClient;
   private final WorksheetClient worksheetClient;

   public AnalyticsService(TransactionClient transactionClient, WorksheetClient worksheetClient) {
       this.transactionClient = transactionClient;
       this.worksheetClient = worksheetClient;
   }

   public void assertOwnership(Long worksheetId, Long callerId) {
       Long owner = worksheetClient.ownerOf(worksheetId);
       if (owner == null || !owner.equals(callerId)) {
           throw new WorksheetAccessException(worksheetId);
       }
   }

   public WorksheetAnalytics forWorksheet(Long worksheetId, TimeGrouping groupBy) {
       List<TransactionData> data = transactionClient.fetchByWorksheet(worksheetId);

       BigDecimal totalGain    = sumByType(data, TransactionType.GAIN);
       BigDecimal totalExpense = sumByType(data, TransactionType.EXPENSE);
       BigDecimal totalNetZero = sumByType(data, TransactionType.NET_ZERO);

       return new WorksheetAnalytics(
               worksheetId,
               groupBy,
               scale(totalGain),
               scale(totalExpense),
               scale(totalNetZero),
               scale(totalGain.subtract(totalExpense)),
               data.size(),
               buildBreakdown(data, groupBy));
   }

   private List<BreakdownCell> buildBreakdown(List<TransactionData> data, TimeGrouping groupBy) {
       Map<String, Map<TransactionCategory, List<TransactionData>>> grouped = data.stream()
               .collect(Collectors.groupingBy(
                       transaction -> periodKey(transaction.transactionDate(), groupBy),
                       TreeMap::new,
                       Collectors.groupingBy(
                               TransactionData::category,
                               () -> new EnumMap<>(TransactionCategory.class),
                               Collectors.toList())));

       List<BreakdownCell> breakdown = new ArrayList<>();
       for (Map.Entry<String, Map<TransactionCategory, List<TransactionData>>> periodEntry : grouped.entrySet()) {
           String period = periodEntry.getKey();
           for (Map.Entry<TransactionCategory, List<TransactionData>> categoryEntry : periodEntry.getValue().entrySet()) {
               List<TransactionData> group = categoryEntry.getValue();
               BigDecimal gain    = sumByType(group, TransactionType.GAIN);
               BigDecimal expense = sumByType(group, TransactionType.EXPENSE);
               breakdown.add(new BreakdownCell(
                       period,
                       categoryEntry.getKey(),
                       scale(gain),
                       scale(expense),
                       scale(gain.subtract(expense)),
                       group.size()));
           }
       }
       return breakdown;
   }

   private String periodKey(LocalDate date, TimeGrouping groupBy) {
       int year = date.getYear();
       return switch (groupBy) {
           case DAY -> date.toString();
           case WEEK -> String.format(Locale.ROOT, "%d-W%02d",
                   date.get(IsoFields.WEEK_BASED_YEAR),
                   date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
           case MONTH -> YearMonth.from(date).toString();
           case YEAR -> String.valueOf(year);
           case FIVE_YEARS -> rangeLabel(floorTo(year, 5), 5);
           case DECADE -> rangeLabel(floorTo(year, 10), 10);
       };
   }

   private int floorTo(int year, int span) {
       return (year / span) * span;
   }

   private String rangeLabel(int start, int span) {
       return start + "-" + (start + span - 1);
   }

   private BigDecimal sumByType(List<TransactionData> data, TransactionType type) {
       return data.stream()
               .filter(transaction -> transaction.type() == type)
               .map(TransactionData::amount)
               .reduce(BigDecimal.ZERO, BigDecimal::add);
   }

   private BigDecimal scale(BigDecimal value) {
       return value.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
   }
}
