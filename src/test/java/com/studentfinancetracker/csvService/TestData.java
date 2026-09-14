package com.studentfinancetracker.csvService;

import com.studentfinancetracker.csvService.Client.Transaction.TransactionData;
import com.studentfinancetracker.csvService.Client.Worksheet.WorksheetData;
import com.studentfinancetracker.csvService.Enums.TransactionCategory;
import com.studentfinancetracker.csvService.Enums.TransactionType;
import com.studentfinancetracker.csvService.Service.CsvFile;
import com.studentfinancetracker.testSupportService.Fixtures;

import org.junit.jupiter.params.provider.Arguments;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.params.provider.Arguments.argumentSet;

/**
 * Test data for csvService: worksheets, the transactions an export reads, and CSV files to import.
 *
 * Flow:
 *   1. createCsvData: build every object fresh. Call it once per test, in @BeforeEach.
 *   2. getCsvData: return the data built by the last createCsvData call.
 *   3. fileWithRows and fileOfRows build a file with the header line followed by the given rows, or
 *      by one row repeated. transactionWithDescription builds an export-side transaction with the
 *      given description.
 *   4. The static Stream methods feed the parameterized tests: invalidRows (a row that breaks one
 *      rule and the exact problem the parser must report), acceptedEdgeRows (rows at a limit that
 *      must be accepted), formulaCases and quotingCases (a description and exactly how an export
 *      must write it) and notYoursOrMissing (a worksheet id and what worksheetService returns for
 *      it, null when the worksheet does not exist).
 *
 * Used by: every csvService test.
 * Uses: Fixtures.
 *
 * Notes:
 *   - SansarOne (user 5) owns worksheet 10, SansarTwo (user 7) owns worksheet 20, worksheet 99 does
 *     not exist, and an import creates worksheet 40. LARGE_OWNER_ID is 1000, outside the range Java
 *     caches Long objects for, so owners must be compared by value.
 *   - The export-side transactions cover a plain description, one with a comma, one with quotes,
 *     one on two lines, a missing one, one starting with '=' (CSV injection) and an amount of
 *     1.5E+3, which must be exported as 1500. roundTripSafe lists everything that must come back
 *     unchanged after an export and a re-import.
 *   - The import files cover a comment and header, no header, comments and blank lines, a quoted
 *     description on two lines, CRLF line endings, an Excel byte-order mark, lower-case values and
 *     a last row without a final newline.
 *   - One invalid row uses an exponent so large that an int calculation of the integer digits
 *     overflows; the parser must still reject it.
 *   - The amount text is limited to 32 characters: invalidRows has one of 33 characters, which must
 *     be refused by its length alone, and acceptedEdgeRows has one of exactly 32 (1 followed by 30
 *     zero decimals), which must still be accepted.
 */
public final class TestData {

    public static final Long SANSAR_ONE_ID = Fixtures.OWNER_USER_ID;
    public static final Long SANSAR_TWO_ID = Fixtures.OTHER_USER_ID;
    public static final Long LARGE_OWNER_ID = 1000L;

    public static final Long SANSAR_ONE_WORKSHEET_ID = Fixtures.OWNED_WORKSHEET_ID;
    public static final Long SANSAR_TWO_WORKSHEET_ID = 20L;
    public static final Long LARGE_OWNER_WORKSHEET_ID = 30L;
    public static final Long IMPORTED_WORKSHEET_ID = 40L;
    public static final Long MISSING_WORKSHEET_ID = Fixtures.MISSING_WORKSHEET_ID;
    public static final Long STORED_CSV_ID = 500L;

    public static final String IMPORT_NAME = "SansarOne's Import";
    public static final String HEADER = "category,type,amount,transactionDate,description";
    public static final String VALID_ROW = "FOOD,EXPENSE,12.50,2026-01-10,SansarOne's lunch";
    public static final String INVALID_ROW = "TRAVEL,EXPENSE,1.00,2026-01-10,SansarOne's trip";

    private static CsvData csvData;

    private TestData() {
    }

    public static CsvData createCsvData() {
        csvData = buildCsvData();
        return csvData;
    }

    public static CsvData getCsvData() {
        if (csvData == null) {
            throw new IllegalStateException("Call TestData.createCsvData() first (in @BeforeEach).");
        }
        return csvData;
    }

    public record CsvData(Worksheets worksheets, Transactions transactions, Files files) {
    }

    public record Worksheets(
            WorksheetData sansarOnesWorksheet,
            WorksheetData sansarTwosWorksheet,
            WorksheetData largeOwnerWorksheet,
            WorksheetData importedWorksheet,
            CsvFile exportedFile
    ) {
    }

    public record Transactions(
            TransactionData lunch,
            TransactionData rent,
            TransactionData quotedDescription,
            TransactionData multiLineDescription,
            TransactionData noDescription,
            TransactionData formulaDescription,
            TransactionData scientificAmount
    ) {
        public List<TransactionData> roundTripSafe() {
            return List.of(lunch, rent, quotedDescription, multiLineDescription, noDescription);
        }
    }

    public record Files(
            String withHeader,
            String withoutHeader,
            String commentsAndBlankLines,
            String multiLineQuoted,
            String windowsLineEndings,
            String withByteOrderMark,
            String lowerCaseValues,
            String noTrailingNewline,
            String onlyComments,
            String headerOnly,
            String empty
    ) {
    }

    private static CsvData buildCsvData() {
        Worksheets worksheets = new Worksheets(
                new WorksheetData(SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID, "SansarOne's Budget", "DRAFT", "FRESH"),
                new WorksheetData(SANSAR_TWO_WORKSHEET_ID, SANSAR_TWO_ID, "SansarTwo's Budget", "DRAFT", "FRESH"),
                new WorksheetData(LARGE_OWNER_WORKSHEET_ID, LARGE_OWNER_ID, "Large Owner Id", "DRAFT", "FRESH"),
                new WorksheetData(IMPORTED_WORKSHEET_ID, SANSAR_ONE_ID, IMPORT_NAME, "DRAFT", "CSV_UPLOAD"),
                new CsvFile("worksheet-" + SANSAR_ONE_WORKSHEET_ID + ".csv", fileWithRows(VALID_ROW)));

        Transactions transactions = new Transactions(
                transaction(100L, TransactionCategory.FOOD, TransactionType.EXPENSE, "12.50", "2026-01-10", "SansarOne's lunch"),
                transaction(101L, TransactionCategory.RENT, TransactionType.EXPENSE, "800.00", "2026-01-01", "Rent, January"),
                transaction(102L, TransactionCategory.SCHOOL, TransactionType.EXPENSE, "45.00", "2026-01-12", "The \"big\" textbook"),
                transaction(103L, TransactionCategory.MISCELLANEOUS, TransactionType.GAIN, "1500.00", "2026-01-15", "Paycheck\nsecond line"),
                transaction(104L, TransactionCategory.MISCELLANEOUS, TransactionType.NET_ZERO, "200.00", "2026-01-25", null),
                transaction(105L, TransactionCategory.FOOD, TransactionType.EXPENSE, "1.00", "2026-01-05", "=SUM(A1:A2)"),
                transaction(106L, TransactionCategory.MISCELLANEOUS, TransactionType.GAIN, "1.5E+3", "2026-01-31", "Bonus"));

        String threeRows = String.join("\n",
                VALID_ROW,
                "RENT,EXPENSE,800.00,2026-01-01,\"Rent, January\"",
                "MISCELLANEOUS,GAIN,1500.00,2026-01-15,SansarOne's paycheck");

        Files files = new Files(
                "# exported by SansarOne\n" + HEADER + "\n" + threeRows + "\n",
                threeRows + "\n",
                HEADER + "\n\n# a note from SansarOne\n" + VALID_ROW + "\n   \n" + "RENT,EXPENSE,800.00,2026-01-01,Rent\n",
                fileWithRows("FOOD,EXPENSE,5.00,2026-01-10,\"first line\nsecond line\"", "RENT,EXPENSE,800.00,2026-01-01,Rent"),
                HEADER + "\r\n" + VALID_ROW + "\r\n" + "RENT,EXPENSE,800.00,2026-01-01,Rent\r\n",
                "\uFEFF" + fileWithRows(VALID_ROW),
                fileWithRows("food,expense,12.50,2026-01-10,SansarOne's lunch"),
                HEADER + "\n" + VALID_ROW,
                "# nothing here\n# still nothing\n\n",
                HEADER + "\n",
                "");

        return new CsvData(worksheets, transactions, files);
    }

    private static TransactionData transaction(Long id, TransactionCategory category, TransactionType type,
                                               String amount, String date, String description) {
        return new TransactionData(id, SANSAR_ONE_WORKSHEET_ID, category, type,
                new BigDecimal(amount), LocalDate.parse(date), description);
    }

    public static String fileWithRows(String... rows) {
        return HEADER + "\n" + String.join("\n", rows) + "\n";
    }

    public static String fileOfRows(String row, int count) {
        return fileWithRows(Collections.nCopies(count, row).toArray(String[]::new));
    }

    public static TransactionData transactionWithDescription(String description) {
        return transaction(130L, TransactionCategory.FOOD, TransactionType.EXPENSE, "1.00", "2026-01-05", description);
    }

    public static Stream<Arguments> invalidRows() {
        String dateRange = "(2000-01-01 to 2100-12-31)";
        return Stream.of(
                argumentSet("too few columns", "FOOD,EXPENSE,12.50", "row 1: expected at least 4 columns, got 3"),
                argumentSet("unknown category", INVALID_ROW, "row 1: invalid category 'TRAVEL'"),
                argumentSet("unknown type", "FOOD,REFUND,1.00,2026-01-10,x", "row 1: invalid type 'REFUND'"),
                argumentSet("amount is not a number", "FOOD,EXPENSE,abc,2026-01-10,x", "row 1: invalid amount 'abc'"),
                argumentSet("amount is empty", "FOOD,EXPENSE,,2026-01-10,x", "row 1: invalid amount ''"),
                argumentSet("negative amount", "FOOD,EXPENSE,-1.00,2026-01-10,x", "row 1: amount must be >= 0"),
                argumentSet("three decimal places", "FOOD,EXPENSE,1.234,2026-01-10,x",
                        "row 1: amount '1.234' has more than 2 decimal places"),
                argumentSet("eleven integer digits", "FOOD,EXPENSE,12345678901,2026-01-10,x",
                        "row 1: amount '12345678901' exceeds the maximum of 10 integer digits"),
                argumentSet("eleven integer digits written with an exponent", "FOOD,EXPENSE,1E+10,2026-01-10,x",
                        "row 1: amount '1E+10' exceeds the maximum of 10 integer digits"),
                argumentSet("exponent so large that int arithmetic overflows", "FOOD,EXPENSE,1E+2147483647,2026-01-10,x",
                        "row 1: amount '1E+2147483647' exceeds the maximum of 10 integer digits"),
                argumentSet("amount text of 33 characters", "FOOD,EXPENSE," + "1".repeat(33) + ",2026-01-10,x",
                        "row 1: amount exceeds 32 characters (33)"),
                argumentSet("impossible month", "FOOD,EXPENSE,1.00,2026-13-01,x",
                        "row 1: invalid transactionDate '2026-13-01' (expected YYYY-MM-DD)"),
                argumentSet("US date format", "FOOD,EXPENSE,1.00,01/10/2026,x",
                        "row 1: invalid transactionDate '01/10/2026' (expected YYYY-MM-DD)"),
                argumentSet("one day too early", "FOOD,EXPENSE,1.00,1999-12-31,x",
                        "row 1: transactionDate '1999-12-31' is out of range " + dateRange),
                argumentSet("one day too late", "FOOD,EXPENSE,1.00,2101-01-01,x",
                        "row 1: transactionDate '2101-01-01' is out of range " + dateRange),
                argumentSet("description of 256 characters", "FOOD,EXPENSE,1.00,2026-01-10," + "d".repeat(256),
                        "row 1: description exceeds 255 characters (256)"));
    }

    public static Stream<Arguments> acceptedEdgeRows() {
        return Stream.of(
                argumentSet("zero amount", "FOOD,EXPENSE,0,2026-01-10,x"),
                argumentSet("zero with decimals", "FOOD,EXPENSE,0.00,2026-01-10,x"),
                argumentSet("largest amount (10 integer digits)", "FOOD,EXPENSE,9999999999.99,2026-01-10,x"),
                argumentSet("ten integer digits written with an exponent", "FOOD,EXPENSE,1E+9,2026-01-10,x"),
                argumentSet("one decimal place", "FOOD,EXPENSE,1.5,2026-01-10,x"),
                argumentSet("trailing zeros beyond 2 places", "FOOD,EXPENSE,1.500,2026-01-10,x"),
                argumentSet("a long run of trailing zeros", "FOOD,EXPENSE,7.25000000000000000000,2026-01-10,x"),
                argumentSet("amount text of exactly 32 characters", "FOOD,EXPENSE,1." + "0".repeat(30) + ",2026-01-10,x"),
                argumentSet("first allowed day", "FOOD,EXPENSE,1.00,2000-01-01,x"),
                argumentSet("last allowed day", "FOOD,EXPENSE,1.00,2100-12-31,x"),
                argumentSet("leap day", "FOOD,EXPENSE,1.00,2028-02-29,x"),
                argumentSet("description of exactly 255 characters", "FOOD,EXPENSE,1.00,2026-01-10," + "d".repeat(255)),
                argumentSet("no description column", "FOOD,EXPENSE,1.00,2026-01-10"),
                argumentSet("empty description", "FOOD,EXPENSE,1.00,2026-01-10,"),
                argumentSet("extra columns are ignored (lenient)", "FOOD,EXPENSE,1.00,2026-01-10,x,extra,more"),
                argumentSet("spaces around values", "  FOOD , EXPENSE , 1.00 , 2026-01-10 ,x"));
    }

    public static Stream<Arguments> formulaCases() {
        return Stream.of(
                argumentSet("starts with =", "=SUM(A1)", "'=SUM(A1)"),
                argumentSet("starts with +", "+1", "'+1"),
                argumentSet("starts with -", "-1", "'-1"),
                argumentSet("starts with @", "@cmd", "'@cmd"),
                argumentSet("starts with tab", "\tTAB", "'\tTAB"),
                argumentSet("starts with carriage return (also quoted)", "\rCR", "\"'\rCR\""),
                argumentSet("formula that also has a comma", "=1,2", "\"'=1,2\""),
                argumentSet("ordinary text is untouched", "SansarOne's lunch", "SansarOne's lunch"),
                argumentSet("a minus sign later is fine", "rent - January", "rent - January"));
    }

    public static Stream<Arguments> quotingCases() {
        return Stream.of(
                argumentSet("comma", "Rent, January", "\"Rent, January\""),
                argumentSet("double quotes are doubled", "The \"big\" textbook", "\"The \"\"big\"\" textbook\""),
                argumentSet("newline", "first\nsecond", "\"first\nsecond\""),
                argumentSet("plain text is not quoted", "plain", "plain"));
    }

    public static Stream<Arguments> notYoursOrMissing() {
        CsvData data = buildCsvData();
        return Stream.of(
                argumentSet("SansarTwo's worksheet (not yours)", SANSAR_TWO_WORKSHEET_ID, data.worksheets().sansarTwosWorksheet()),
                argumentSet("missing worksheet", MISSING_WORKSHEET_ID, null));
    }

}
