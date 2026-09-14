package com.studentfinancetracker.csvService.Service;

import com.studentfinancetracker.csvService.Client.Transaction.TransactionClient;
import com.studentfinancetracker.csvService.Client.Transaction.TransactionData;
import com.studentfinancetracker.csvService.TestData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import org.assertj.core.groups.Tuple;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.web.client.ResourceAccessException;

import java.util.List;
import java.util.regex.Pattern;

import static com.studentfinancetracker.csvService.TestData.HEADER;
import static com.studentfinancetracker.csvService.TestData.SANSAR_ONE_WORKSHEET_ID;
import static com.studentfinancetracker.csvService.TestData.transactionWithDescription;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests CsvService, the export builder, with transactionService mocked at the TransactionClient
 * port: the metadata lines and the header, one row per transaction in the order received, RFC 4180
 * quoting, protection against CSV injection, plain amounts, the filename, an empty worksheet, and
 * a round trip through CsvParser.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - The exportedAt line comes from the system clock, not an injected Clock, so only its format is
 *     checked.
 *   - A description escaped against CSV injection keeps its leading quote when the file is read
 *     back. One test documents this known limitation; roundTripSafe lists only the transactions
 *     that come back unchanged.
 *   - A transaction without a description is exported as an empty field and read back as an empty
 *     description, so the round trip compares a missing description as empty.
 *   - CsvService checks no ownership (CsvDataToObject does that before calling it), so these tests
 *     are not tagged authz.
 */
@ExtendWith(MockitoExtension.class)
class CsvServiceTest {

    private static final Pattern EXPORTED_AT =
            Pattern.compile("# exportedAt: \\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}(:\\d{2}(\\.\\d+)?)?");

    @Mock
    private TransactionClient transactionClient;

    private CsvService csvService;
    private TestData.Transactions transactions;

    @BeforeEach
    void setUp() {
        TestData.createCsvData();
        transactions = TestData.getCsvData().transactions();
        csvService = new CsvService(transactionClient);
    }

    private CsvFile exportOf(List<TransactionData> rows) {
        when(transactionClient.fetchByWorksheet(SANSAR_ONE_WORKSHEET_ID)).thenReturn(rows);
        return csvService.exportWorksheet(SANSAR_ONE_WORKSHEET_ID);
    }

    private static Tuple asParsed(TransactionData transaction) {
        return tuple(transaction.category(), transaction.type(), transaction.amount(), transaction.transactionDate(),
                transaction.description() == null ? "" : transaction.description());
    }

    @Test
    void export_startsWithFiveMetadataLines_thenTheHeader() {
        List<String> lines = exportOf(List.of(transactions.lunch(), transactions.rent())).content().lines().toList();

        assertThat(lines.get(0)).isEqualTo("# StudentFinanceTracker worksheet export");
        assertThat(lines.get(1)).isEqualTo("# schemaVersion: 1");
        assertThat(lines.get(2)).isEqualTo("# worksheetId: " + SANSAR_ONE_WORKSHEET_ID);
        assertThat(lines.get(3)).matches(EXPORTED_AT);
        assertThat(lines.get(4)).isEqualTo("# transactionCount: 2");
        assertThat(lines.get(5)).isEqualTo(HEADER);
    }

    @Test
    void export_writesOneRowPerTransaction_inTheOrderReceived_andReadsTransactionServiceOnce() {
        List<String> lines = exportOf(List.of(transactions.lunch(), transactions.rent())).content().lines().toList();

        assertThat(lines).hasSize(8);
        assertThat(lines.get(6)).isEqualTo("FOOD,EXPENSE,12.50,2026-01-10,SansarOne's lunch");
        assertThat(lines.get(7)).isEqualTo("RENT,EXPENSE,800.00,2026-01-01,\"Rent, January\"");
        verify(transactionClient).fetchByWorksheet(SANSAR_ONE_WORKSHEET_ID);
        verifyNoMoreInteractions(transactionClient);
    }

    @Test
    void emptyWorksheet_isStillAValidFile_withTheMetadataAndTheHeaderOnly() {
        CsvFile file = exportOf(List.of());
        List<String> lines = file.content().lines().toList();

        assertThat(lines).hasSize(6);
        assertThat(lines.get(4)).isEqualTo("# transactionCount: 0");
        assertThat(file.content()).endsWith(HEADER + "\n");
    }

    @Test
    void filename_isTheWorksheetIdAsACsvFile() {
        CsvFile file = exportOf(List.of(transactions.lunch()));

        assertThat(file.filename()).isEqualTo("worksheet-" + SANSAR_ONE_WORKSHEET_ID + ".csv");
    }

    @Test
    void amountWrittenWithAnExponent_isExportedAsPlainDigits() {
        CsvFile file = exportOf(List.of(transactions.scientificAmount()));

        assertThat(file.content()).endsWith("MISCELLANEOUS,GAIN,1500,2026-01-31,Bonus\n");
        assertThat(file.content()).doesNotContain("E+");
    }

    @ParameterizedTest
    @MethodSource("com.studentfinancetracker.csvService.TestData#formulaCases")
    void descriptionThatCouldRunAsAFormula_isEscaped_andOrdinaryTextIsLeftAlone(String description, String expected) {
        CsvFile file = exportOf(List.of(transactionWithDescription(description)));

        assertThat(file.content()).endsWith("FOOD,EXPENSE,1.00,2026-01-05," + expected + "\n");
    }

    @ParameterizedTest
    @MethodSource("com.studentfinancetracker.csvService.TestData#quotingCases")
    void descriptionWithACommaQuoteOrLineBreak_isQuotedPerRfc4180(String description, String expected) {
        CsvFile file = exportOf(List.of(transactionWithDescription(description)));

        assertThat(file.content()).endsWith("FOOD,EXPENSE,1.00,2026-01-05," + expected + "\n");
    }

    @Test
    void roundTripSafeTransactions_exportedThenParsed_comeBackUnchanged_inTheSameOrder() {
        List<TransactionData> original = transactions.roundTripSafe();
        CsvFile file = exportOf(original);

        List<CsvParser.ParsedRow> parsed = new CsvParser().parse(file.content());

        assertThat(parsed)
                .extracting(CsvParser.ParsedRow::category, CsvParser.ParsedRow::type, CsvParser.ParsedRow::amount,
                        CsvParser.ParsedRow::transactionDate, CsvParser.ParsedRow::description)
                .containsExactlyElementsOf(original.stream().map(CsvServiceTest::asParsed).toList());
    }

    @Test
    void formulaEscapedDescription_comesBackWithItsLeadingQuote_aKnownLimitation() {
        CsvFile file = exportOf(List.of(transactions.formulaDescription()));

        List<CsvParser.ParsedRow> parsed = new CsvParser().parse(file.content());

        assertThat(parsed).hasSize(1);
        assertThat(parsed.get(0).description()).isEqualTo("'" + transactions.formulaDescription().description());
    }

    @Test
    void transactionServiceFailing_propagatesUnchanged() {
        ResourceAccessException failure = new ResourceAccessException("transactionService unavailable");
        when(transactionClient.fetchByWorksheet(SANSAR_ONE_WORKSHEET_ID)).thenThrow(failure);

        assertThatThrownBy(() -> csvService.exportWorksheet(SANSAR_ONE_WORKSHEET_ID)).isSameAs(failure);
    }

}