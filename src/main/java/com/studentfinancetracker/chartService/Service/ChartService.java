package com.studentfinancetracker.chartService.Service;

import com.studentfinancetracker.chartService.Client.Analytics.AnalyticsBreakdownCell;
import com.studentfinancetracker.chartService.Client.Analytics.AnalyticsClient;
import com.studentfinancetracker.chartService.Client.Analytics.AnalyticsData;
import com.studentfinancetracker.chartService.Client.Worksheet.WorksheetClient;
import com.studentfinancetracker.chartService.Enums.TimeGrouping;
import com.studentfinancetracker.chartService.Enums.TransactionCategory;
import com.studentfinancetracker.chartService.Exception.WorksheetAccessException;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Reshapes analytics into structures a charting library can plot directly. It never calculates:
 * every number comes from analyticsService, so charts and analytics can never disagree.
 *
 * Flow:
 *   1. assertOwnership: ask worksheetService who owns the worksheet and answer 404 unless that is
 *      the caller.
 *   2. forWorksheet: fetch the worksheet's analytics for the requested grouping from
 *      analyticsService.
 *   3. Collect the periods (in the order analytics returns them, which is chronological) and the
 *      categories that occur.
 *   4. Build one chart per key: pie is the total expense per category; bar is the total expense per
 *      period; line is the net per period; groupedBar and stackedBar are the expense of each
 *      category in each period. The last two hold the same data, and the frontend decides how to
 *      draw it. A combination with no transactions is zero.
 *
 * Used by: ChartDataToObject, on behalf of ChartController.
 * Uses: AnalyticsClient, WorksheetClient.
 *
 * Notes:
 *   - One /charts request causes two internal calls in a row: chartService calls analyticsService,
 *     which calls transactionService.
 */
@Service
public class ChartService {

   private final AnalyticsClient analyticsClient;
   private final WorksheetClient worksheetClient;

   public ChartService(AnalyticsClient analyticsClient, WorksheetClient worksheetClient) {
       this.analyticsClient = analyticsClient;
       this.worksheetClient = worksheetClient;
   }

   public void assertOwnership(Long worksheetId, Long callerId) {
       Long owner = worksheetClient.ownerOf(worksheetId);
       if (owner == null || !owner.equals(callerId)) {
           throw new WorksheetAccessException(worksheetId);
       }
   }

   public WorksheetCharts forWorksheet(Long worksheetId, TimeGrouping groupBy) {
       AnalyticsData analytics = analyticsClient.fetchAnalytics(worksheetId, groupBy);
       List<AnalyticsBreakdownCell> cells = analytics.breakdown();

       List<String> periods = distinctPeriods(cells);
       List<TransactionCategory> categories = distinctCategories(cells);
       ChartData categoryOverTime = categoryOverTime(cells, periods, categories);

       Map<String, ChartData> graphs = new LinkedHashMap<>();
       graphs.put("pie", pieExpenseByCategory(cells, categories));
       graphs.put("bar", totalPerPeriod(cells, periods, "Expense", AnalyticsBreakdownCell::totalExpense));
       graphs.put("line", totalPerPeriod(cells, periods, "Net", AnalyticsBreakdownCell::net));
       graphs.put("groupedBar", categoryOverTime);
       graphs.put("stackedBar", categoryOverTime);

       return new WorksheetCharts(analytics.worksheetId(), analytics.groupBy(), graphs);
   }

   private List<String> distinctPeriods(List<AnalyticsBreakdownCell> cells) {
       return cells.stream().map(AnalyticsBreakdownCell::period).distinct().toList();
   }

   private List<TransactionCategory> distinctCategories(List<AnalyticsBreakdownCell> cells) {
       return cells.stream()
               .map(AnalyticsBreakdownCell::category)
               .distinct()
               .sorted(Comparator.comparingInt(Enum::ordinal))
               .toList();
   }

   private ChartData pieExpenseByCategory(List<AnalyticsBreakdownCell> cells, List<TransactionCategory> categories) {
       Map<TransactionCategory, BigDecimal> byCategory = new EnumMap<>(TransactionCategory.class);
       for (AnalyticsBreakdownCell cell : cells) {
           byCategory.merge(cell.category(), cell.totalExpense(), BigDecimal::add);
       }
       List<String> labels = categories.stream().map(Enum::name).toList();
       List<BigDecimal> data = categories.stream()
               .map(category -> byCategory.getOrDefault(category, BigDecimal.ZERO))
               .toList();
       return new ChartData(labels, List.of(new ChartDataset("Expense by category", data)));
   }

   private ChartData totalPerPeriod(List<AnalyticsBreakdownCell> cells, List<String> periods,
                                    String seriesLabel, Function<AnalyticsBreakdownCell, BigDecimal> measure) {
       Map<String, BigDecimal> byPeriod = new LinkedHashMap<>();
       for (AnalyticsBreakdownCell cell : cells) {
           byPeriod.merge(cell.period(), measure.apply(cell), BigDecimal::add);
       }
       List<BigDecimal> data = periods.stream()
               .map(period -> byPeriod.getOrDefault(period, BigDecimal.ZERO))
               .toList();
       return new ChartData(periods, List.of(new ChartDataset(seriesLabel, data)));
   }

   private ChartData categoryOverTime(List<AnalyticsBreakdownCell> cells, List<String> periods,
                                      List<TransactionCategory> categories) {
       Map<TransactionCategory, Map<String, BigDecimal>> matrix = new EnumMap<>(TransactionCategory.class);
       for (AnalyticsBreakdownCell cell : cells) {
           matrix.computeIfAbsent(cell.category(), category -> new LinkedHashMap<>())
                   .merge(cell.period(), cell.totalExpense(), BigDecimal::add);
       }
       List<ChartDataset> datasets = new ArrayList<>();
       for (TransactionCategory category : categories) {
           Map<String, BigDecimal> row = matrix.getOrDefault(category, Map.of());
           List<BigDecimal> data = periods.stream()
                   .map(period -> row.getOrDefault(period, BigDecimal.ZERO))
                   .toList();
           datasets.add(new ChartDataset(category.name(), data));
       }
       return new ChartData(periods, datasets);
   }
}
