package com.studentfinancetracker.analyticsService.Service;

import com.studentfinancetracker.analyticsService.Client.Transaction.TransactionClient;
import com.studentfinancetracker.analyticsService.Client.Transaction.TransactionData;
import com.studentfinancetracker.analyticsService.Client.Worksheet.WorksheetClient;
import com.studentfinancetracker.analyticsService.Enums.TimeGrouping;
import com.studentfinancetracker.analyticsService.Enums.TransactionCategory;
import com.studentfinancetracker.analyticsService.Exception.WorksheetAccessException;
import com.studentfinancetracker.analyticsService.TestData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.ResourceAccessException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

import static com.studentfinancetracker.analyticsService.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.*;

/**
 * Tests AnalyticsService with both clients mocked: the ownership check, the totals and the net
 * balance, rounding, and the breakdown by period and category for every grouping.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - assertMoney compares an amount by value and also requires exactly two decimal places, because
 *     every figure analytics returns is rounded to cents.
 *   - The expected totals and cells come from TestData's sansarOnesWorksheet, roundingCase and
 *     acrossTheNewYear.
 */
@ExtendWith(MockitoExtension.class)
class AnalyticsServiceTest {

    @Mock
    private TransactionClient transactionClient;

    @Mock
    private WorksheetClient worksheetClient;

    private AnalyticsService analyticsService;
    private TestData.Transactions transactions;

    @BeforeEach
    void setUp() {
        TestData.createTransactions();
        transactions = TestData.getTransactions();
        analyticsService = new AnalyticsService(transactionClient, worksheetClient);
    }

    private static void assertMoney(BigDecimal actual, String expected) {
        assertThat(actual).isEqualByComparingTo(expected);
        assertThat(actual.scale()).isEqualTo(2);
    }

    private static BreakdownCell cell(String period, TransactionCategory category,
                                      String gain, String expense, String net, int count) {
        return new BreakdownCell(period, category, new BigDecimal(gain), new BigDecimal(expense), new BigDecimal(net), count);
    }

    private WorksheetAnalytics analyze(List<TransactionData> rows, TimeGrouping groupBy) {
        when(transactionClient.fetchByWorksheet(SANSAR_ONE_WORKSHEET_ID)).thenReturn(rows);
        return analyticsService.forWorksheet(SANSAR_ONE_WORKSHEET_ID, groupBy);
    }

    @Nested
    @Tag("authz")
    class Ownership {

        @Test
        void owner_passes_andNoTransactionsAreFetchedByTheCheck() {
            when(worksheetClient.ownerOf(SANSAR_ONE_WORKSHEET_ID)).thenReturn(SANSAR_ONE_ID);

            assertThatCode(() -> analyticsService.assertOwnership(SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID))
                    .doesNotThrowAnyException();

            verify(worksheetClient, times(1)).ownerOf(SANSAR_ONE_WORKSHEET_ID);
            verifyNoInteractions(transactionClient);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.analyticsService.TestData#notYoursOrMissing")
        void notYoursOrMissing_isNotFound_neverForbidden(Long worksheetId, Long reportedOwner) {
            when(worksheetClient.ownerOf(worksheetId)).thenReturn(reportedOwner);

            assertThatThrownBy(() -> analyticsService.assertOwnership(worksheetId, SANSAR_ONE_ID))
                    .isInstanceOf(WorksheetAccessException.class)
                    .hasMessage("Worksheet not found: " + worksheetId);

            verifyNoInteractions(transactionClient);
        }

        @Test
        void notYours_andMissing_lookIdentical() {
            when(worksheetClient.ownerOf(SANSAR_TWO_WORKSHEET_ID)).thenReturn(SANSAR_TWO_ID);
            when(worksheetClient.ownerOf(MISSING_WORKSHEET_ID)).thenReturn(null);

            Throwable notYours = catchThrowable(() -> analyticsService.assertOwnership(SANSAR_TWO_WORKSHEET_ID, SANSAR_ONE_ID));
            Throwable notThere = catchThrowable(() -> analyticsService.assertOwnership(MISSING_WORKSHEET_ID, SANSAR_ONE_ID));

            assertThat(notYours).isExactlyInstanceOf(WorksheetAccessException.class);
            assertThat(notThere).isExactlyInstanceOf(WorksheetAccessException.class);
            assertThat(notYours.getMessage()).isEqualTo("Worksheet not found: " + SANSAR_TWO_WORKSHEET_ID);
            assertThat(notThere.getMessage()).isEqualTo("Worksheet not found: " + MISSING_WORKSHEET_ID);
        }

        @Test
        void ownershipIsSymmetric_sansarTwoCannotReachSansarOnesWorksheet() {
            when(worksheetClient.ownerOf(SANSAR_ONE_WORKSHEET_ID)).thenReturn(SANSAR_ONE_ID);

            assertThatThrownBy(() -> analyticsService.assertOwnership(SANSAR_ONE_WORKSHEET_ID, SANSAR_TWO_ID))
                    .isInstanceOf(WorksheetAccessException.class);
        }

        @Test
        void nullCaller_isRejected_failsClosed() {
            when(worksheetClient.ownerOf(SANSAR_ONE_WORKSHEET_ID)).thenReturn(SANSAR_ONE_ID);

            assertThatThrownBy(() -> analyticsService.assertOwnership(SANSAR_ONE_WORKSHEET_ID, null))
                    .isInstanceOf(WorksheetAccessException.class);
        }

        @Test
        void largeOwnerId_isMatchedByValue_notByReference() {
            when(worksheetClient.ownerOf(LARGE_OWNER_WORKSHEET_ID)).thenReturn(LARGE_OWNER_ID);
            Long caller = Long.valueOf(LARGE_OWNER_ID.longValue());

            assertThat(caller).isNotSameAs(LARGE_OWNER_ID);
            assertThatCode(() -> analyticsService.assertOwnership(LARGE_OWNER_WORKSHEET_ID, caller))
                    .doesNotThrowAnyException();
        }

        @Test
        void worksheetServiceUnreachable_errorPropagates() {
            when(worksheetClient.ownerOf(SANSAR_ONE_WORKSHEET_ID)).thenThrow(new ResourceAccessException("Read timed out"));

            assertThatThrownBy(() -> analyticsService.assertOwnership(SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID))
                    .isInstanceOf(ResourceAccessException.class);
        }
    }

    @Nested
    class Totals {

        @Test
        void fullWorksheet_totalsAreCorrect() {
            WorksheetAnalytics result = analyze(transactions.sansarOnesWorksheet(), TimeGrouping.MONTH);

            assertThat(result.worksheetId()).isEqualTo(SANSAR_ONE_WORKSHEET_ID);
            assertThat(result.groupBy()).isEqualTo(TimeGrouping.MONTH);
            assertMoney(result.totalGain(), "2000.00");
            assertMoney(result.totalExpense(), "972.50");
            assertMoney(result.totalNetZero(), "200.00");
            assertMoney(result.netBalance(), "1027.50");
            assertThat(result.transactionCount()).isEqualTo(7);
            verify(transactionClient, times(1)).fetchByWorksheet(SANSAR_ONE_WORKSHEET_ID);
            verifyNoInteractions(worksheetClient);
        }

        @Test
        void netZero_isCounted_butNeverMovesTheBalance() {
            WorksheetAnalytics result = analyze(List.of(transactions.transfer()), TimeGrouping.MONTH);

            assertMoney(result.totalNetZero(), "200.00");
            assertMoney(result.totalGain(), "0.00");
            assertMoney(result.totalExpense(), "0.00");
            assertMoney(result.netBalance(), "0.00");
            assertThat(result.transactionCount()).isEqualTo(1);
        }

        @Test
        void moreExpensesThanGains_givesANegativeBalance() {
            WorksheetAnalytics result = analyze(List.of(transactions.rent(), transactions.lunch()), TimeGrouping.MONTH);

            assertMoney(result.netBalance(), "-812.50");
        }

        @Test
        void emptyWorksheet_isAllZeros_withNoBreakdown() {
            WorksheetAnalytics result = analyze(List.of(), TimeGrouping.MONTH);

            assertMoney(result.totalGain(), "0.00");
            assertMoney(result.totalExpense(), "0.00");
            assertMoney(result.totalNetZero(), "0.00");
            assertMoney(result.netBalance(), "0.00");
            assertThat(result.transactionCount()).isZero();
            assertThat(result.breakdown()).isEmpty();
        }

        @Test
        void money_roundsHalfUp_toTwoDecimals() {
            WorksheetAnalytics result = analyze(transactions.roundingCase(), TimeGrouping.MONTH);

            assertMoney(result.totalGain(), "0.01");
            assertMoney(result.totalExpense(), "0.00");
            assertMoney(result.netBalance(), "0.00");
        }

        @ParameterizedTest
        @EnumSource(TimeGrouping.class)
        void grouping_changesOnlyThePeriods_neverTheTotals(TimeGrouping groupBy) {
            WorksheetAnalytics result = analyze(transactions.sansarOnesWorksheet(), groupBy);

            assertMoney(result.netBalance(), "1027.50");
            assertThat(result.groupBy()).isEqualTo(groupBy);
            assertThat(result.breakdown().stream().mapToInt(BreakdownCell::count).sum()).isEqualTo(7);
        }
    }

    @Nested
    class Breakdown {

        @Test
        void month_oneCellPerPeriodAndCategory_sortedByPeriodThenCategory() {
            WorksheetAnalytics result = analyze(transactions.sansarOnesWorksheet(), TimeGrouping.MONTH);

            assertThat(result.breakdown()).containsExactly(
                    cell("2026-01", TransactionCategory.FOOD, "0.00", "52.50", "-52.50", 2),
                    cell("2026-01", TransactionCategory.RENT, "0.00", "800.00", "-800.00", 1),
                    cell("2026-01", TransactionCategory.MISCELLANEOUS, "1500.00", "0.00", "1500.00", 2),
                    cell("2026-02", TransactionCategory.SCHOOL, "500.00", "120.00", "380.00", 2));
        }

        @Test
        void netZeroOnlyCell_hasZeroMoney_butStillCountsTheTransaction() {
            WorksheetAnalytics result = analyze(List.of(transactions.transfer()), TimeGrouping.DAY);

            assertThat(result.breakdown()).containsExactly(
                    cell("2026-01-25", TransactionCategory.MISCELLANEOUS, "0.00", "0.00", "0.00", 1));
        }

        @Test
        void weeks_sortChronologically_acrossTheNewYear() {
            WorksheetAnalytics result = analyze(transactions.acrossTheNewYear(), TimeGrouping.WEEK);

            assertThat(result.breakdown()).extracting(BreakdownCell::period)
                    .containsExactly("2024-W52", "2025-W01", "2025-W02");
        }

        @Test
        void weekLabels_useTheSameDigits_whateverTheServersLocale() {
            Locale original = Locale.getDefault();
            try {
                Locale.setDefault(Locale.forLanguageTag("ar-SA"));

                WorksheetAnalytics result = analyze(transactions.acrossTheNewYear(), TimeGrouping.WEEK);

                assertThat(result.breakdown()).extracting(BreakdownCell::period)
                        .containsExactly("2024-W52", "2025-W01", "2025-W02");
            } finally {
                Locale.setDefault(original);
            }
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.analyticsService.TestData#periodKeyCases")
        void everyGrouping_labelsThePeriodCorrectly(TimeGrouping groupBy, TransactionData transaction, String expectedPeriod) {
            WorksheetAnalytics result = analyze(List.of(transaction), groupBy);

            assertThat(result.breakdown()).extracting(BreakdownCell::period).containsExactly(expectedPeriod);
        }

        @Test
        void everyCellAmount_carriesExactlyTwoDecimals() {
            WorksheetAnalytics result = analyze(transactions.sansarOnesWorksheet(), TimeGrouping.DAY);

            assertThat(result.breakdown()).allSatisfy(cell -> {
                assertThat(cell.totalGain().scale()).isEqualTo(2);
                assertThat(cell.totalExpense().scale()).isEqualTo(2);
                assertThat(cell.net().scale()).isEqualTo(2);
            });
        }
    }

}
