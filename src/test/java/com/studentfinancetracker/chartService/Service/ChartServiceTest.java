package com.studentfinancetracker.chartService.Service;

import com.studentfinancetracker.chartService.Client.Analytics.AnalyticsClient;
import com.studentfinancetracker.chartService.Client.Analytics.AnalyticsData;
import com.studentfinancetracker.chartService.Client.Worksheet.WorksheetClient;
import com.studentfinancetracker.chartService.Enums.TimeGrouping;
import com.studentfinancetracker.chartService.Exception.WorksheetAccessException;
import com.studentfinancetracker.chartService.TestData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.web.client.ResourceAccessException;

import java.math.BigDecimal;
import java.util.List;

import static com.studentfinancetracker.chartService.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.*;

/**
 * Tests ChartService with both clients mocked: the ownership check, and the shape of every chart
 * (pie, bar, line, groupedBar, stackedBar) built from TestData's analytics results.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - assertSeries compares values numerically, because a zero filled in by chartService is
 *     BigDecimal.ZERO while a zero from analyticsService is 0.00.
 *   - Only expenses are charted in pie, bar, groupedBar and stackedBar, so a category with only
 *     income charts as 0. A period or category with no entries is filled with 0.
 *   - chartService never recalculates: it shows analyticsService's numbers as given, and it trusts
 *     analyticsService to send the periods already sorted.
 */
@ExtendWith(MockitoExtension.class)
class ChartServiceTest {

    @Mock
    private AnalyticsClient analyticsClient;

    @Mock
    private WorksheetClient worksheetClient;

    private ChartService chartService;
    private TestData.Analytics analytics;

    @BeforeEach
    void setUp() {
        TestData.createAnalytics();
        analytics = TestData.getAnalytics();
        chartService = new ChartService(analyticsClient, worksheetClient);
    }

    private WorksheetCharts chartsFor(AnalyticsData data) {
        when(analyticsClient.fetchAnalytics(SANSAR_ONE_WORKSHEET_ID, TimeGrouping.MONTH)).thenReturn(data);
        return chartService.forWorksheet(SANSAR_ONE_WORKSHEET_ID, TimeGrouping.MONTH);
    }

    private static void assertSeries(List<BigDecimal> actual, String... expected) {
        assertThat(actual).hasSize(expected.length);
        for (int i = 0; i < expected.length; i++) {
            assertThat(actual.get(i)).as("value %d", i).isEqualByComparingTo(expected[i]);
        }
    }

    @Nested
    @Tag("authz")
    class Ownership {

        @Test
        void owner_passes_andTheCheckNeverCallsAnalytics() {
            when(worksheetClient.ownerOf(SANSAR_ONE_WORKSHEET_ID)).thenReturn(SANSAR_ONE_ID);

            assertThatCode(() -> chartService.assertOwnership(SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID))
                    .doesNotThrowAnyException();

            verify(worksheetClient, times(1)).ownerOf(SANSAR_ONE_WORKSHEET_ID);
            verifyNoInteractions(analyticsClient);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.chartService.TestData#notYoursOrMissing")
        void notYoursOrMissing_isNotFound_neverForbidden(Long worksheetId, Long reportedOwner) {
            when(worksheetClient.ownerOf(worksheetId)).thenReturn(reportedOwner);

            assertThatThrownBy(() -> chartService.assertOwnership(worksheetId, SANSAR_ONE_ID))
                    .isInstanceOf(WorksheetAccessException.class)
                    .hasMessage("Worksheet not found: " + worksheetId);

            verifyNoInteractions(analyticsClient);
        }

        @Test
        void notYours_andMissing_lookIdentical() {
            when(worksheetClient.ownerOf(SANSAR_TWO_WORKSHEET_ID)).thenReturn(SANSAR_TWO_ID);
            when(worksheetClient.ownerOf(MISSING_WORKSHEET_ID)).thenReturn(null);

            Throwable notYours = catchThrowable(() -> chartService.assertOwnership(SANSAR_TWO_WORKSHEET_ID, SANSAR_ONE_ID));
            Throwable notThere = catchThrowable(() -> chartService.assertOwnership(MISSING_WORKSHEET_ID, SANSAR_ONE_ID));

            assertThat(notYours).isExactlyInstanceOf(WorksheetAccessException.class);
            assertThat(notThere).isExactlyInstanceOf(WorksheetAccessException.class);
            assertThat(notYours.getMessage()).isEqualTo("Worksheet not found: " + SANSAR_TWO_WORKSHEET_ID);
            assertThat(notThere.getMessage()).isEqualTo("Worksheet not found: " + MISSING_WORKSHEET_ID);
        }

        @Test
        void ownershipIsSymmetric_sansarTwoCannotReachSansarOnesWorksheet() {
            when(worksheetClient.ownerOf(SANSAR_ONE_WORKSHEET_ID)).thenReturn(SANSAR_ONE_ID);

            assertThatThrownBy(() -> chartService.assertOwnership(SANSAR_ONE_WORKSHEET_ID, SANSAR_TWO_ID))
                    .isInstanceOf(WorksheetAccessException.class);
        }

        @Test
        void nullCaller_isRejected_failsClosed() {
            when(worksheetClient.ownerOf(SANSAR_ONE_WORKSHEET_ID)).thenReturn(SANSAR_ONE_ID);

            assertThatThrownBy(() -> chartService.assertOwnership(SANSAR_ONE_WORKSHEET_ID, null))
                    .isInstanceOf(WorksheetAccessException.class);
        }

        @Test
        void largeOwnerId_isMatchedByValue_notByReference() {
            when(worksheetClient.ownerOf(LARGE_OWNER_WORKSHEET_ID)).thenReturn(LARGE_OWNER_ID);
            Long caller = Long.valueOf(LARGE_OWNER_ID.longValue());

            assertThat(caller).isNotSameAs(LARGE_OWNER_ID);
            assertThatCode(() -> chartService.assertOwnership(LARGE_OWNER_WORKSHEET_ID, caller))
                    .doesNotThrowAnyException();
        }

        @Test
        void worksheetServiceUnreachable_errorPropagates() {
            when(worksheetClient.ownerOf(SANSAR_ONE_WORKSHEET_ID)).thenThrow(new ResourceAccessException("Read timed out"));

            assertThatThrownBy(() -> chartService.assertOwnership(SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID))
                    .isInstanceOf(ResourceAccessException.class);
        }
    }

    @Nested
    class ChartShapes {

        @Test
        void allFiveGraphs_arePresent_inAFixedOrder() {
            WorksheetCharts charts = chartsFor(analytics.sansarOnesMonth());

            assertThat(charts.graphs()).containsOnlyKeys("pie", "bar", "line", "groupedBar", "stackedBar");
            assertThat(charts.graphs().keySet()).containsExactly("pie", "bar", "line", "groupedBar", "stackedBar");
            assertThat(charts.worksheetId()).isEqualTo(SANSAR_ONE_WORKSHEET_ID);
            assertThat(charts.groupBy()).isEqualTo("MONTH");
            verify(analyticsClient, times(1)).fetchAnalytics(SANSAR_ONE_WORKSHEET_ID, TimeGrouping.MONTH);
            verifyNoInteractions(worksheetClient);
        }

        @Test
        void pie_isExpensePerCategory_inEnumOrder_evenWhenAnalyticsListedThemOutOfOrder() {
            ChartData pie = chartsFor(analytics.sansarOnesMonth()).graphs().get("pie");

            assertThat(pie.labels()).containsExactly("FOOD", "SCHOOL", "RENT", "MISCELLANEOUS");
            assertThat(pie.datasets()).hasSize(1);
            assertThat(pie.datasets().get(0).label()).isEqualTo("Expense by category");
            assertSeries(pie.datasets().get(0).data(), "52.50", "120.00", "800.00", "0.00");
        }

        @Test
        void bar_isTotalExpensePerPeriod() {
            ChartData bar = chartsFor(analytics.sansarOnesMonth()).graphs().get("bar");

            assertThat(bar.labels()).containsExactly("2026-01", "2026-02");
            assertThat(bar.datasets().get(0).label()).isEqualTo("Expense");
            assertSeries(bar.datasets().get(0).data(), "852.50", "120.00");
        }

        @Test
        void line_isNetPerPeriod() {
            ChartData line = chartsFor(analytics.sansarOnesMonth()).graphs().get("line");

            assertThat(line.labels()).containsExactly("2026-01", "2026-02");
            assertThat(line.datasets().get(0).label()).isEqualTo("Net");
            assertSeries(line.datasets().get(0).data(), "647.50", "380.00");
        }

        @Test
        void groupedBar_isOneSeriesPerCategory_zeroFilledWhereACategoryHasNoEntries() {
            ChartData grouped = chartsFor(analytics.sansarOnesMonth()).graphs().get("groupedBar");

            assertThat(grouped.labels()).containsExactly("2026-01", "2026-02");
            assertThat(grouped.datasets()).extracting(ChartDataset::label)
                    .containsExactly("FOOD", "SCHOOL", "RENT", "MISCELLANEOUS");
            assertSeries(grouped.datasets().get(0).data(), "52.50", "0");
            assertSeries(grouped.datasets().get(1).data(), "0", "120.00");
            assertSeries(grouped.datasets().get(2).data(), "800.00", "0");
            assertSeries(grouped.datasets().get(3).data(), "0.00", "0");
        }

        @Test
        void stackedBar_isTheSameDataAsGroupedBar() {
            WorksheetCharts charts = chartsFor(analytics.sansarOnesMonth());

            assertThat(charts.graphs().get("stackedBar")).isEqualTo(charts.graphs().get("groupedBar"));
        }

        @Test
        void chart_neverRecalculates_itShowsAnalyticsNumbersAsGiven() {
            ChartData line = chartsFor(analytics.netNotRecalculated()).graphs().get("line");

            assertSeries(line.datasets().get(0).data(), "999.00");
        }

        @Test
        void periods_keepAnalyticsOrder_chartDoesNotReSortThem() {
            ChartData bar = chartsFor(analytics.periodsAsGiven()).graphs().get("bar");

            assertThat(bar.labels()).containsExactly("2026-02", "2026-01");
            assertSeries(bar.datasets().get(0).data(), "20.00", "10.00");
        }

        @Test
        void netZeroOnlyCell_chartsAsZero_butItsCategoryStillAppears() {
            WorksheetCharts charts = chartsFor(analytics.netZeroOnly());

            assertThat(charts.graphs().get("pie").labels()).containsExactly("MISCELLANEOUS");
            assertSeries(charts.graphs().get("pie").datasets().get(0).data(), "0.00");
            assertSeries(charts.graphs().get("bar").datasets().get(0).data(), "0.00");
        }

        @Test
        void emptyWorksheet_givesEmptyCharts_notAnError() {
            WorksheetCharts charts = chartsFor(analytics.emptyWorksheet());

            assertThat(charts.graphs()).hasSize(5);
            assertThat(charts.graphs().get("pie").labels()).isEmpty();
            assertThat(charts.graphs().get("pie").datasets().get(0).data()).isEmpty();
            assertThat(charts.graphs().get("bar").labels()).isEmpty();
            assertThat(charts.graphs().get("line").datasets().get(0).data()).isEmpty();
            assertThat(charts.graphs().get("groupedBar").datasets()).isEmpty();
        }
    }

}
