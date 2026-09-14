package com.studentfinancetracker.transactionService;

import com.studentfinancetracker.testSupportService.Fixtures;
import com.studentfinancetracker.transactionService.Enums.TransactionCategory;
import com.studentfinancetracker.transactionService.Enums.TransactionType;
import com.studentfinancetracker.transactionService.Model.Transaction;

import org.junit.jupiter.params.provider.Arguments;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.params.provider.Arguments.argumentSet;

/**
 * Test data for transactionService: stored transactions, the values an update writes, and the dates
 * and amounts for the validation tests.
 *
 * Flow:
 *   1. createTransactions: build every transaction fresh. Call it once per test, in @BeforeEach.
 *   2. getTransactions: return the transactions built by the last createTransactions call.
 *   3. existsInRepository: whether a mocked repository should find a transaction. Only the missing
 *      one is not there.
 *   4. The static Stream methods feed the parameterized tests: sansarOnesTransactions (SansarOne's
 *      three rows), notYoursOrMissing (what SansarOne must not reach, SansarTwo's row and the
 *      missing one, which must look identical to them), validDates and invalidDates (both ends of
 *      the allowed range and the day past each), and validAmounts and invalidAmounts.
 *
 * Used by: every transactionService test.
 * Uses: Fixtures.
 *
 * Notes:
 *   - SansarOne (user 5) owns worksheet 10 and its lunch, rent and paycheck transactions. SansarTwo
 *     (user 7) owns worksheet 20 and its textbook transaction. User 1000 owns worksheet 30;
 *     LARGE_OWNER_ID is outside the range Java caches Long objects for, so owners must be compared
 *     by value. Worksheet 99 and transaction 999 do not exist.
 *   - updatedValues is not a stored row: it holds the values the update tests write, a different
 *     category and type, a zero amount and no description, all of which are allowed.
 *   - Allowed dates run from 2000-01-01 to 2100-12-31.
 *   - Amounts must fit DECIMAL(12,2): at most 10 integer digits and 2 decimals. They are given as
 *     text and turned into BigDecimal by the test, so the huge exponents are never printed in full.
 *     invalidAmounts includes amounts that @Digits itself lets through, such as an exponent so
 *     large that int arithmetic overflows.
 */
public final class TestData {

    public static final Long SANSAR_ONE_ID = Fixtures.OWNER_USER_ID;
    public static final Long SANSAR_TWO_ID = Fixtures.OTHER_USER_ID;
    public static final Long LARGE_OWNER_ID = 1000L;

    public static final Long SANSAR_ONE_WORKSHEET_ID = Fixtures.OWNED_WORKSHEET_ID;
    public static final Long SANSAR_TWO_WORKSHEET_ID = 20L;
    public static final Long LARGE_OWNER_WORKSHEET_ID = 30L;
    public static final Long MISSING_WORKSHEET_ID = Fixtures.MISSING_WORKSHEET_ID;
    public static final Long MISSING_TRANSACTION_ID = 999L;

    public static final LocalDate MIN_DATE = LocalDate.of(2000, 1, 1);
    public static final LocalDate MAX_DATE = LocalDate.of(2100, 12, 31);
    public static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 1, 15, 12, 0);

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
            Transaction ownedTransaction,
            Transaction secondOwnedTransaction,
            Transaction gainTransaction,
            Transaction otherUsersTransaction,
            Transaction missingTransaction,
            Transaction largeOwnerTransaction,
            Transaction updatedValues
    ) {
        public List<Transaction> sansarOnesTransactions() {
            return List.of(ownedTransaction, secondOwnedTransaction, gainTransaction);
        }
    }

    public static boolean existsInRepository(Transaction transaction) {
        return !MISSING_TRANSACTION_ID.equals(transaction.getId());
    }

    private static Transactions buildTransactions() {
        return new Transactions(
                stored(100L, SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID, TransactionCategory.FOOD, TransactionType.EXPENSE,
                        "12.50", LocalDate.of(2026, 1, 10), "SansarOne's lunch"),
                stored(101L, SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID, TransactionCategory.RENT, TransactionType.EXPENSE,
                        "800.00", LocalDate.of(2026, 1, 1), "SansarOne's rent"),
                stored(102L, SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID, TransactionCategory.MISCELLANEOUS, TransactionType.GAIN,
                        "1500.00", LocalDate.of(2026, 1, 15), "SansarOne's paycheck"),
                stored(200L, SANSAR_TWO_WORKSHEET_ID, SANSAR_TWO_ID, TransactionCategory.SCHOOL, TransactionType.EXPENSE,
                        "45.00", LocalDate.of(2026, 1, 12), "SansarTwo's textbook"),
                stored(MISSING_TRANSACTION_ID, MISSING_WORKSHEET_ID, SANSAR_ONE_ID, TransactionCategory.FOOD, TransactionType.EXPENSE,
                        "1.00", LocalDate.of(2026, 1, 1), "Never Saved"),
                stored(300L, LARGE_OWNER_WORKSHEET_ID, LARGE_OWNER_ID, TransactionCategory.FOOD, TransactionType.EXPENSE,
                        "5.00", LocalDate.of(2026, 1, 5), "Large owner id"),
                new Transaction(null, null, TransactionCategory.SCHOOL, TransactionType.NET_ZERO,
                        new BigDecimal("0.00"), LocalDate.of(2026, 2, 2), null));
    }

    private static Transaction stored(Long id, Long worksheetId, Long userId, TransactionCategory category,
                                      TransactionType type, String amount, LocalDate date, String description) {
        Transaction transaction = new Transaction(worksheetId, userId, category, type, new BigDecimal(amount), date, description);
        ReflectionTestUtils.setField(transaction, "id", id);
        ReflectionTestUtils.setField(transaction, "createdAt", CREATED_AT);
        return transaction;
    }

    public static Stream<Arguments> sansarOnesTransactions() {
        Transactions t = buildTransactions();
        return Stream.of(
                argumentSet("ownedTransaction (expense)", t.ownedTransaction()),
                argumentSet("secondOwnedTransaction (rent)", t.secondOwnedTransaction()),
                argumentSet("gainTransaction (income)", t.gainTransaction()));
    }

    public static Stream<Arguments> notYoursOrMissing() {
        Transactions t = buildTransactions();
        return Stream.of(
                argumentSet("SansarTwo's transaction (not yours)", t.otherUsersTransaction()),
                argumentSet("missing transaction", t.missingTransaction()));
    }

    public static Stream<Arguments> validDates() {
        return Stream.of(
                argumentSet("first allowed day (2000-01-01)", MIN_DATE),
                argumentSet("last allowed day (2100-12-31)", MAX_DATE),
                argumentSet("a normal day", LocalDate.of(2026, 1, 10)),
                argumentSet("leap day", LocalDate.of(2028, 2, 29)));
    }

    public static Stream<Arguments> invalidDates() {
        return Stream.of(
                argumentSet("one day too early (1999-12-31)", MIN_DATE.minusDays(1)),
                argumentSet("one day too late (2101-01-01)", MAX_DATE.plusDays(1)),
                argumentSet("far past (1900-01-01)", LocalDate.of(1900, 1, 1)),
                argumentSet("far future (9999-12-31)", LocalDate.of(9999, 12, 31)));
    }

    public static Stream<Arguments> validAmounts() {
        return Stream.of(
                argumentSet("zero", "0"),
                argumentSet("zero with decimals", "0.00"),
                argumentSet("an ordinary amount", "12.50"),
                argumentSet("one decimal place", "1.5"),
                argumentSet("largest amount (10 integer digits, 2 decimals)", "9999999999.99"),
                argumentSet("ten integer digits written with an exponent", "1E+9"),
                argumentSet("a small exponent form", "1.5E+2"));
    }

    public static Stream<Arguments> invalidAmounts() {
        return Stream.of(
                argumentSet("eleven integer digits", "10000000000"),
                argumentSet("eleven integer digits written with an exponent", "1E+10"),
                argumentSet("three decimal places", "1.234"),
                argumentSet("trailing zeros in a third decimal place", "1.500"),
                argumentSet("a tiny fraction", "0.001"),
                argumentSet("exponent so large that int arithmetic overflows", "1E+2147483647"),
                argumentSet("many digits and an overflowing exponent", "123456789012E+2147483640"));
    }

}
