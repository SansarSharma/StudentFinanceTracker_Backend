package com.studentfinancetracker.analyticsService;

import com.studentfinancetracker.analyticsService.Client.Transaction.TransactionData;
import com.studentfinancetracker.analyticsService.Enums.TimeGrouping;
import com.studentfinancetracker.analyticsService.Enums.TransactionCategory;
import com.studentfinancetracker.analyticsService.Enums.TransactionType;
import com.studentfinancetracker.testSupportService.Fixtures;

import org.junit.jupiter.params.provider.Arguments;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.params.provider.Arguments.argumentSet;

/**
 * Test data for analyticsService: the transactions analytics receives from transactionService.
 *
 * Flow:
 *   1. createTransactions: build every transaction fresh. Call it once per test, in @BeforeEach.
 *   2. getTransactions: return the transactions built by the last createTransactions call.
 *   3. The static Stream methods feed the parameterized tests: periodKeyCases (a grouping, a
 *      transaction and the period label it must land in) and notYoursOrMissing (a worksheet id and
 *      the owner worksheetService reports for it, null when the worksheet does not exist).
 *
 * Used by: every analyticsService test.
 * Uses: Fixtures.
 *
 * Notes:
 *   - SansarOne (user 5) owns worksheet 10, SansarTwo (user 7) owns worksheet 20, and worksheet 99
 *     does not exist.
 *   - LARGE_OWNER_ID is 1000, outside the range Java caches Long objects for, so owners must be
 *     compared by value.
 *   - sansarOnesWorksheet returns its seven transactions out of order, so the service has to sort
 *     them. Its totals are: gain 2000.00, expense 972.50, net-zero 200.00, net balance 1027.50.
 *   - roundingCase is a gain of 0.005 and an expense of 0.004, which round to 0.01 and 0.00.
 *   - acrossTheNewYear holds one expense in each of ISO weeks 2024-W52, 2025-W01 and 2025-W02,
 *     given out of order.
 */
public final class TestData {

    public static final Long SANSAR_ONE_ID = Fixtures.OWNER_USER_ID;
    public static final Long SANSAR_TWO_ID = Fixtures.OTHER_USER_ID;
    public static final Long LARGE_OWNER_ID = 1000L;

    public static final Long SANSAR_ONE_WORKSHEET_ID = Fixtures.OWNED_WORKSHEET_ID;
    public static final Long SANSAR_TWO_WORKSHEET_ID = 20L;
    public static final Long LARGE_OWNER_WORKSHEET_ID = 30L;
    public static final Long MISSING_WORKSHEET_ID = Fixtures.MISSING_WORKSHEET_ID;

    private static Transactions transactions;

    private TestData() {
    }

    public static Transactions createTransactions() {
        transactions = buildTransactions();
        return transactions;
    }

    public static Transactions getTransactions() {
        if (transactions == null) {
            throw new IllegalStateException("Call TestData.createTransactions() first (in @BeforeEach).");
        }
        return transactions;
    }

    public record Transactions(
            TransactionData lunch,
            TransactionData groceries,
            TransactionData rent,
            TransactionData textbook,
            TransactionData paycheck,
            TransactionData scholarship,
            TransactionData transfer,
            TransactionData roundingGain,
            TransactionData roundingExpense,
            List<TransactionData> acrossTheNewYear
    ) {
        public List<TransactionData> sansarOnesWorksheet() {
            return List.of(textbook, transfer, lunch, scholarship, rent, paycheck, groceries);
        }

        public List<TransactionData> roundingCase() {
            return List.of(roundingGain, roundingExpense);
        }
    }

    private static Transactions buildTransactions() {
        return new Transactions(
                row(100L, TransactionCategory.FOOD, TransactionType.EXPENSE, "12.50", "2026-01-10"),
                row(101L, TransactionCategory.FOOD, TransactionType.EXPENSE, "40.00", "2026-01-20"),
                row(102L, TransactionCategory.RENT, TransactionType.EXPENSE, "800.00", "2026-01-01"),
                row(103L, TransactionCategory.SCHOOL, TransactionType.EXPENSE, "120.00", "2026-02-03"),
                row(104L, TransactionCategory.MISCELLANEOUS, TransactionType.GAIN, "1500.00", "2026-01-15"),
                row(105L, TransactionCategory.SCHOOL, TransactionType.GAIN, "500.00", "2026-02-01"),
                row(106L, TransactionCategory.MISCELLANEOUS, TransactionType.NET_ZERO, "200.00", "2026-01-25"),
                row(107L, TransactionCategory.MISCELLANEOUS, TransactionType.GAIN, "0.005", "2026-01-05"),
                row(108L, TransactionCategory.MISCELLANEOUS, TransactionType.EXPENSE, "0.004", "2026-01-05"),
                List.of(
                        row(110L, TransactionCategory.FOOD, TransactionType.EXPENSE, "10.00", "2025-01-06"),
                        row(111L, TransactionCategory.FOOD, TransactionType.EXPENSE, "10.00", "2024-12-23"),
                        row(112L, TransactionCategory.FOOD, TransactionType.EXPENSE, "10.00", "2024-12-30")));
    }

    private static TransactionData row(Long id, TransactionCategory category, TransactionType type,
                                       String amount, String date) {
        return new TransactionData(id, SANSAR_ONE_WORKSHEET_ID, category, type,
                new BigDecimal(amount), LocalDate.parse(date));
    }

    public static Stream<Arguments> periodKeyCases() {
        return Stream.of(
                argumentSet("DAY", TimeGrouping.DAY, onDate("2026-01-10"), "2026-01-10"),
                argumentSet("WEEK — zero-padded", TimeGrouping.WEEK, onDate("2026-01-10"), "2026-W02"),
                argumentSet("WEEK — Dec 30 belongs to next year's week 1", TimeGrouping.WEEK, onDate("2024-12-30"), "2025-W01"),
                argumentSet("WEEK — Jan 1 belongs to last year's week 53", TimeGrouping.WEEK, onDate("2021-01-01"), "2020-W53"),
                argumentSet("MONTH", TimeGrouping.MONTH, onDate("2026-01-10"), "2026-01"),
                argumentSet("YEAR", TimeGrouping.YEAR, onDate("2026-01-10"), "2026"),
                argumentSet("FIVE_YEARS — first year of a span", TimeGrouping.FIVE_YEARS, onDate("2025-01-01"), "2025-2029"),
                argumentSet("FIVE_YEARS — last year of a span", TimeGrouping.FIVE_YEARS, onDate("2029-12-31"), "2025-2029"),
                argumentSet("FIVE_YEARS — next span starts", TimeGrouping.FIVE_YEARS, onDate("2030-01-01"), "2030-2034"),
                argumentSet("DECADE — last year of a decade", TimeGrouping.DECADE, onDate("2029-12-31"), "2020-2029"),
                argumentSet("DECADE — next decade starts", TimeGrouping.DECADE, onDate("2030-01-01"), "2030-2039"),
                argumentSet("DECADE — earliest allowed date", TimeGrouping.DECADE, onDate("2000-01-01"), "2000-2009"),
                argumentSet("DECADE — latest allowed date", TimeGrouping.DECADE, onDate("2100-12-31"), "2100-2109"));
    }

    private static TransactionData onDate(String date) {
        return row(120L, TransactionCategory.FOOD, TransactionType.EXPENSE, "1.00", date);
    }

    public static Stream<Arguments> notYoursOrMissing() {
        return Stream.of(
                argumentSet("SansarTwo's worksheet (not yours)", SANSAR_TWO_WORKSHEET_ID, SANSAR_TWO_ID),
                argumentSet("missing worksheet", MISSING_WORKSHEET_ID, null));
    }

}
