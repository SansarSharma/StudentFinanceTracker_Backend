package com.studentfinancetracker.csvService.Service;

import com.studentfinancetracker.csvService.Enums.TransactionCategory;
import com.studentfinancetracker.csvService.Enums.TransactionType;
import com.studentfinancetracker.csvService.Exception.CsvValidationException;
import com.studentfinancetracker.csvService.TestData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import static com.studentfinancetracker.csvService.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * Tests CsvParser, which is pure: raw text in, validated rows or a CsvValidationException out, so
 * no mocks are needed. Covers reading files, rejecting them, the 1000-row limit and the cap on the
 * number of listed problems.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - problemsIn runs the parser on a file that must fail and returns the reported problems.
 *     headedFileOf builds a file of one row repeated under the header.
 *   - Every accepted amount is handed on with at most two decimal places, because
 *     transactionService refuses more; passing "1.500" on as written would fail the import half
 *     way, after the worksheet was created.
 *   - The whole file is validated before anything is returned, so good rows around a bad one are
 *     not returned, and a file over the row limit gets only the limit message, not one error per
 *     row.
 *   - The row limit is enforced while the file is split, so parsing stops early and a problem
 *     further down the file is never reached.
 *   - The amount text is limited to 32 characters and checked by its length before it is turned
 *     into a number, so a million-digit amount is refused at once; converting it would take
 *     minutes. The problem names only the length, never the text, and goes through the same
 *     problem list as every other row error, so it counts toward the cap of 50.
 */
class CsvParserTest {

    private static final String ROW_LIMIT_EXCEEDED = "import exceeds the 1000-row limit (more than 1000 data rows)";
    private static final String TOO_LONG_AMOUNT = "1".repeat(33);

    private final CsvParser parser = new CsvParser();
    private TestData.Files files;

    @BeforeEach
    void setUp() {
        TestData.createCsvData();
        files = TestData.getCsvData().files();
    }

    private List<String> problemsIn(String content) {
        CsvValidationException failure = catchThrowableOfType(CsvValidationException.class, () -> parser.parse(content));
        assertThat(failure).as("expected the file to be rejected").isNotNull();
        return failure.getDetails();
    }

    private static String headedFileOf(String row, int count) {
        return HEADER + "\n" + (row + "\n").repeat(count);
    }

    private static void assertIsSansarOnesLunch(CsvParser.ParsedRow row) {
        assertThat(row.category()).isEqualTo(TransactionCategory.FOOD);
        assertThat(row.type()).isEqualTo(TransactionType.EXPENSE);
        assertThat(row.amount()).isEqualByComparingTo("12.50");
        assertThat(row.transactionDate()).isEqualTo(LocalDate.of(2026, 1, 10));
        assertThat(row.description()).isEqualTo("SansarOne's lunch");
    }

    @Nested
    class ReadingFiles {

        @Test
        void fileWithHeaderAndComment_parsesEveryRow() {
            List<CsvParser.ParsedRow> rows = parser.parse(files.withHeader());

            assertThat(rows).hasSize(3);
            assertIsSansarOnesLunch(rows.get(0));
            assertThat(rows.get(1).description()).isEqualTo("Rent, January");
        }

        @Test
        void fileWithoutHeader_keepsItsFirstRow_insteadOfDiscardingIt() {
            List<CsvParser.ParsedRow> rows = parser.parse(files.withoutHeader());

            assertThat(rows).hasSize(3);
            assertIsSansarOnesLunch(rows.get(0));
        }

        @Test
        void headerIsRecognized_inAnyCase_andWithSpaces() {
            String shoutedHeader = "  CATEGORY ,TYPE,AMOUNT,TRANSACTIONDATE,DESCRIPTION\n" + VALID_ROW + "\n";

            assertThat(parser.parse(shoutedHeader)).hasSize(1);
        }

        @Test
        void commentsAndBlankLines_areSkipped() {
            assertThat(parser.parse(files.commentsAndBlankLines())).hasSize(2);
        }

        @Test
        void multiLineQuotedDescription_staysOneRow() {
            List<CsvParser.ParsedRow> rows = parser.parse(files.multiLineQuoted());

            assertThat(rows).hasSize(2);
            assertThat(rows.get(0).description()).isEqualTo("first line\nsecond line");
        }

        @Test
        void hashInsideAQuotedField_isText_notAComment() {
            List<CsvParser.ParsedRow> rows = parser.parse(fileWithRows("FOOD,EXPENSE,1.00,2026-01-10,\"line one\n# not a comment\""));

            assertThat(rows.get(0).description()).isEqualTo("line one\n# not a comment");
        }

        @Test
        void doubledQuotes_insideAQuotedField_becomeOneQuote() {
            List<CsvParser.ParsedRow> rows = parser.parse(fileWithRows("FOOD,EXPENSE,1.00,2026-01-10,\"say \"\"hi\"\"\""));

            assertThat(rows.get(0).description()).isEqualTo("say \"hi\"");
        }

        @Test
        void windowsLineEndings_areHandled() {
            List<CsvParser.ParsedRow> rows = parser.parse(files.windowsLineEndings());

            assertThat(rows).hasSize(2);
            assertIsSansarOnesLunch(rows.get(0));
        }

        @Test
        void excelByteOrderMark_isStripped_soTheHeaderIsStillRecognized() {
            List<CsvParser.ParsedRow> rows = parser.parse(files.withByteOrderMark());

            assertThat(rows).hasSize(1);
            assertIsSansarOnesLunch(rows.get(0));
        }

        @Test
        void lowerCaseCategoryAndType_areAccepted() {
            assertIsSansarOnesLunch(parser.parse(files.lowerCaseValues()).get(0));
        }

        @Test
        void lastRowWithoutATrailingNewline_isStillRead() {
            assertThat(parser.parse(files.noTrailingNewline())).hasSize(1);
        }

        @Test
        void descriptionIsKeptExactlyAsWritten_includingItsSpaces() {
            List<CsvParser.ParsedRow> rows = parser.parse(fileWithRows("FOOD,EXPENSE,1.00,2026-01-10,  spaced out  "));

            assertThat(rows.get(0).description()).isEqualTo("  spaced out  ");
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.csvService.TestData#acceptedEdgeRows")
        void rowsRightAtTheLimits_areAccepted(String row) {
            assertThat(parser.parse(fileWithRows(row))).hasSize(1);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.csvService.TestData#acceptedEdgeRows")
        void everyAcceptedAmount_isHandedOnWithAtMostTwoDecimals(String row) {
            BigDecimal amount = parser.parse(fileWithRows(row)).get(0).amount();

            assertThat(amount.scale()).isLessThanOrEqualTo(2);
        }

        @Test
        void trailingZerosBeyondTwoDecimals_areDropped_withoutChangingTheValue() {
            assertThat(parser.parse(fileWithRows("FOOD,EXPENSE,1.500,2026-01-10,x")).get(0).amount())
                    .isEqualTo(new BigDecimal("1.50"));
            assertThat(parser.parse(fileWithRows("FOOD,EXPENSE,7.25000000000000000000,2026-01-10,x")).get(0).amount())
                    .isEqualTo(new BigDecimal("7.25"));
        }

        @Test
        void amountsAlreadyWithinTwoDecimals_areLeftExactlyAsWritten() {
            assertThat(parser.parse(fileWithRows("FOOD,EXPENSE,1.5,2026-01-10,x")).get(0).amount())
                    .isEqualTo(new BigDecimal("1.5"));
            assertThat(parser.parse(fileWithRows(VALID_ROW)).get(0).amount()).isEqualTo(new BigDecimal("12.50"));
        }

        @Test
        void exactly1000Rows_isAccepted() {
            assertThat(parser.parse(fileOfRows(VALID_ROW, 1000))).hasSize(1000);
        }

        @Test
        void exactly1000Rows_underAHeader_isAccepted_theHeaderDoesNotCountTowardTheLimit() {
            assertThat(parser.parse(headedFileOf(VALID_ROW, 1000))).hasSize(1000);
        }

        @Test
        void commentsAndBlankLines_doNotCountTowardTheLimit() {
            String annotated = (VALID_ROW + "\n# a note\n\n").repeat(1000);

            assertThat(parser.parse(annotated)).hasSize(1000);
        }
    }

    @Nested
    class RejectingFiles {

        @Test
        void emptyFile_hasNoDataRows() {
            assertThat(problemsIn(files.empty())).containsExactly("no data rows found");
        }

        @Test
        void onlyComments_hasNoDataRows() {
            assertThat(problemsIn(files.onlyComments())).containsExactly("no data rows found");
        }

        @Test
        void headerOnly_hasNoDataRows() {
            assertThat(problemsIn(files.headerOnly())).containsExactly("no data rows found");
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.csvService.TestData#invalidRows")
        void eachBrokenRule_isReportedExactly(String row, String expectedProblem) {
            assertThat(problemsIn(fileWithRows(row))).containsExactly(expectedProblem);
        }

        @Test
        void everyProblemInOneRow_isReported_notJustTheFirst() {
            assertThat(problemsIn(fileWithRows("TRAVEL,REFUND,abc,not-a-date,x"))).containsExactly(
                    "row 1: invalid category 'TRAVEL'",
                    "row 1: invalid type 'REFUND'",
                    "row 1: invalid amount 'abc'",
                    "row 1: invalid transactionDate 'not-a-date' (expected YYYY-MM-DD)");
        }

        @Test
        void rowNumbers_countDataRowsOnly_notTheHeaderOrComments() {
            String file = HEADER + "\n# a comment\n" + VALID_ROW + "\n" + INVALID_ROW + "\n";

            assertThat(problemsIn(file)).containsExactly("row 2: invalid category 'TRAVEL'");
        }

        @Test
        void oneBadRow_rejectsTheWholeFile_noPartialResult() {
            assertThat(problemsIn(fileWithRows(VALID_ROW, INVALID_ROW, VALID_ROW))).hasSize(1);
        }

        @Test
        void unterminatedQuote_isRejected_insteadOfSwallowingTheRestOfTheFile() {
            assertThat(problemsIn(fileWithRows("FOOD,EXPENSE,1.00,2026-01-10,\"never closed", VALID_ROW)))
                    .containsExactly("unterminated quoted field — a '\"' was opened but never closed");
        }

        @Test
        void row1001_exceedsTheCap() {
            assertThat(problemsIn(fileOfRows(VALID_ROW, 1001))).containsExactly(ROW_LIMIT_EXCEEDED);
        }

        @Test
        void row1001_underAHeader_exceedsTheCap() {
            assertThat(problemsIn(headedFileOf(VALID_ROW, 1001))).containsExactly(ROW_LIMIT_EXCEEDED);
        }

        @Test
        void theRowCap_isCheckedBeforeAnyRowValidation() {
            assertThat(problemsIn(fileOfRows(INVALID_ROW, 1001))).containsExactly(ROW_LIMIT_EXCEEDED);
        }

        @Test
        void aHugeFile_isRefusedWithTheSameMessage_withoutListingEveryRow() {
            assertThat(problemsIn(fileOfRows(VALID_ROW, 100_000))).containsExactly(ROW_LIMIT_EXCEEDED);
        }

        @Test
        void theCap_stopsParsingPartWay_soAProblemFurtherDownIsNeverReached() {
            String file = (VALID_ROW + "\n").repeat(2000) + "FOOD,EXPENSE,1.00,2026-01-10,\"never closed";

            assertThat(problemsIn(file)).containsExactly(ROW_LIMIT_EXCEEDED);
        }

        @Test
        void aMillionDigitAmount_isRefusedByItsLength_withinASecond_andIsNeverEchoedBack() {
            String hugeAmount = "1" + "0".repeat(999_999);
            String file = fileWithRows("FOOD,EXPENSE," + hugeAmount + ",2026-01-10,x");

            List<String> problems = assertTimeoutPreemptively(Duration.ofSeconds(1), () -> problemsIn(file));

            assertThat(problems).containsExactly("row 1: amount exceeds 32 characters (1000000)");
        }

        @Test
        void aTooLongAmount_isReportedAlongsideTheRowsOtherProblems() {
            assertThat(problemsIn(fileWithRows("TRAVEL,EXPENSE," + TOO_LONG_AMOUNT + ",not-a-date,x"))).containsExactly(
                    "row 1: invalid category 'TRAVEL'",
                    "row 1: amount exceeds 32 characters (33)",
                    "row 1: invalid transactionDate 'not-a-date' (expected YYYY-MM-DD)");
        }

        @Test
        void theAmountLimit_appliesToTheTextWithoutItsSurroundingSpaces() {
            String paddedAmount = "   " + "1." + "0".repeat(30) + "   ";

            assertThat(parser.parse(fileWithRows("FOOD,EXPENSE," + paddedAmount + ",2026-01-10,x"))).hasSize(1);
        }
    }

    @Nested
    class ErrorListCap {

        @Test
        void fiftyProblems_areAllListed() {
            assertThat(problemsIn(fileOfRows(INVALID_ROW, 50))).hasSize(50).noneMatch(problem -> problem.startsWith("..."));
        }

        @Test
        void fiftyOneProblems_listFifty_plusASingularSummary() {
            List<String> problems = problemsIn(fileOfRows(INVALID_ROW, 51));

            assertThat(problems).hasSize(51);
            assertThat(problems.get(0)).isEqualTo("row 1: invalid category 'TRAVEL'");
            assertThat(problems.get(50)).isEqualTo("...and 1 more problem");
        }

        @Test
        void tooLongAmounts_countTowardTheFiftyProblemCap() {
            List<String> problems = problemsIn(fileOfRows("FOOD,EXPENSE," + TOO_LONG_AMOUNT + ",2026-01-10,x", 51));

            assertThat(problems).hasSize(51);
            assertThat(problems.get(49)).isEqualTo("row 50: amount exceeds 32 characters (33)");
            assertThat(problems.get(50)).isEqualTo("...and 1 more problem");
        }

        @Test
        void sixtyProblems_listFifty_plusAPluralSummary() {
            List<String> problems = problemsIn(fileOfRows(INVALID_ROW, 60));

            assertThat(problems).hasSize(51);
            assertThat(problems.get(49)).isEqualTo("row 50: invalid category 'TRAVEL'");
            assertThat(problems.get(50)).isEqualTo("...and 10 more problems");
        }
    }

}