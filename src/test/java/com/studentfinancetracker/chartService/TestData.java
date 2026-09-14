package com.studentfinancetracker.chartService;

import com.studentfinancetracker.chartService.Client.Analytics.AnalyticsBreakdownCell;
import com.studentfinancetracker.chartService.Client.Analytics.AnalyticsData;
import com.studentfinancetracker.chartService.Enums.TransactionCategory;
import com.studentfinancetracker.testSupportService.Fixtures;

import org.junit.jupiter.params.provider.Arguments;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.params.provider.Arguments.argumentSet;

/**
 * Test data for chartService: the analytics results chartService receives from analyticsService.
 *
 * Flow:
 *   1. createAnalytics: build every analytics result fresh. Call it once per test, in @BeforeEach.
 *   2. getAnalytics: return the results built by the last createAnalytics call.
 *   3. notYoursOrMissing feeds the parameterized tests: a worksheet id and the owner
 *      worksheetService reports for it, null when the worksheet does not exist.
 *
 * Used by: every chartService test.
 * Uses: Fixtures.
 *
 * Notes:
 *   - SansarOne (user 5) owns worksheet 10, SansarTwo (user 7) owns worksheet 20, and worksheet 99
 *     does not exist. LARGE_OWNER_ID is 1000, outside the range Java caches Long objects for, so
 *     owners must be compared by value.
 *   - sansarOnesMonth has two months and four cells. January's categories are listed out of enum
 *     order (MISCELLANEOUS, FOOD, RENT), so chartService has to sort them.
 *   - emptyWorksheet has no transactions. netZeroOnly has one cell with no money and a count of 1.
 *     netNotRecalculated has a net that is not gain minus expense, to show chartService never
 *     recomputes. periodsAsGiven lists February before January.
 *   - chartService reads only the worksheet id, the grouping and the breakdown; the totals are
 *     filled in but never used.
 */
public final class TestData {

    public static final Long SANSAR_ONE_ID = Fixtures.OWNER_USER_ID;
    public static final Long SANSAR_TWO_ID = Fixtures.OTHER_USER_ID;
    public static final Long LARGE_OWNER_ID = 1000L;

    public static final Long SANSAR_ONE_WORKSHEET_ID = Fixtures.OWNED_WORKSHEET_ID;
    public static final Long SANSAR_TWO_WORKSHEET_ID = 20L;
    public static final Long LARGE_OWNER_WORKSHEET_ID = 30L;
    public static final Long MISSING_WORKSHEET_ID = Fixtures.MISSING_WORKSHEET_ID;

    private static Analytics analytics;

    private TestData() {
    }

    public static Analytics createAnalytics() {
        analytics = buildAnalytics();
        return analytics;
    }

    public static Analytics getAnalytics() {
        if (analytics == null) {
            throw new IllegalStateException("Call TestData.createAnalytics() first (in @BeforeEach).");
        }
        return analytics;
    }

    public record Analytics(
            AnalyticsData sansarOnesMonth,
            AnalyticsData emptyWorksheet,
            AnalyticsData netZeroOnly,
            AnalyticsData netNotRecalculated,
            AnalyticsData periodsAsGiven
    ) {
    }

    private static Analytics buildAnalytics() {
        return new Analytics(
                analyticsOf(List.of(
                        cell("2026-01", TransactionCategory.MISCELLANEOUS, "1500.00", "0.00", "1500.00", 2),
                        cell("2026-01", TransactionCategory.FOOD, "0.00", "52.50", "-52.50", 2),
                        cell("2026-01", TransactionCategory.RENT, "0.00", "800.00", "-800.00", 1),
                        cell("2026-02", TransactionCategory.SCHOOL, "500.00", "120.00", "380.00", 2))),
                analyticsOf(List.of()),
                analyticsOf(List.of(
                        cell("2026-01-25", TransactionCategory.MISCELLANEOUS, "0.00", "0.00", "0.00", 1))),
                analyticsOf(List.of(
                        cell("2026-01", TransactionCategory.FOOD, "10.00", "3.00", "999.00", 1))),
                analyticsOf(List.of(
                        cell("2026-02", TransactionCategory.FOOD, "0.00", "20.00", "-20.00", 1),
                        cell("2026-01", TransactionCategory.FOOD, "0.00", "10.00", "-10.00", 1))));
    }

    private static AnalyticsData analyticsOf(List<AnalyticsBreakdownCell> breakdown) {
        return new AnalyticsData(SANSAR_ONE_WORKSHEET_ID, "MONTH",
                new BigDecimal("2000.00"), new BigDecimal("972.50"), new BigDecimal("200.00"),
                new BigDecimal("1027.50"), breakdown.stream().mapToInt(AnalyticsBreakdownCell::count).sum(), breakdown);
    }

    private static AnalyticsBreakdownCell cell(String period, TransactionCategory category,
                                               String gain, String expense, String net, int count) {
        return new AnalyticsBreakdownCell(period, category,
                new BigDecimal(gain), new BigDecimal(expense), new BigDecimal(net), count);
    }

    public static Stream<Arguments> notYoursOrMissing() {
        return Stream.of(
                argumentSet("SansarTwo's worksheet (not yours)", SANSAR_TWO_WORKSHEET_ID, SANSAR_TWO_ID),
                argumentSet("missing worksheet", MISSING_WORKSHEET_ID, null));
    }

}
