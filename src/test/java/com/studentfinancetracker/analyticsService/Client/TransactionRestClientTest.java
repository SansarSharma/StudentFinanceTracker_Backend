package com.studentfinancetracker.analyticsService.Client;

import com.studentfinancetracker.analyticsService.Client.Transaction.TransactionData;
import com.studentfinancetracker.analyticsService.Client.Transaction.TransactionRestClient;
import com.studentfinancetracker.analyticsService.TestData;
import com.studentfinancetracker.testSupportService.FakeUpstream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;

import static com.studentfinancetracker.analyticsService.TestData.SANSAR_ONE_ID;
import static com.studentfinancetracker.analyticsService.TestData.SANSAR_ONE_WORKSHEET_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests analyticsService's TransactionRestClient against a fake transactionService: the request it
 * sends, how it reads the transactions, and that a failing or hanging transactionService fails the
 * call within the read timeout.
 *
 * Uses: TestData, FakeUpstream.
 *
 * Notes:
 *   - Responses are built in transactionService's internal JSON shape, including the userId and
 *     description that analytics does not read.
 *   - Every module keeps its own copy of the enums, so a category this module does not know fails
 *     the call (503) instead of being counted wrongly.
 */
class TransactionRestClientTest {

    private static final String SERVICE_TOKEN = "test-service-token";

    private FakeUpstream transactionService;
    private TransactionRestClient client;
    private TestData.Transactions transactions;

    @BeforeEach
    void setUp() throws IOException {
        TestData.createTransactions();
        transactions = TestData.getTransactions();
        transactionService = FakeUpstream.start();
        client = new TransactionRestClient(transactionService.baseUrl(), SERVICE_TOKEN,
                Duration.ofSeconds(2), Duration.ofMillis(500));
    }

    @AfterEach
    void tearDown() {
        transactionService.close();
    }

    private static String toJson(TransactionData row) {
        return """
                {"id":%d,"worksheetId":%d,"userId":%d,"category":"%s","type":"%s","amount":%s,"transactionDate":"%s","description":"row %d"}
                """.formatted(row.id(), row.worksheetId(), SANSAR_ONE_ID, row.category(), row.type(),
                row.amount().toPlainString(), row.transactionDate(), row.id()).strip();
    }

    private static String toJsonArray(List<TransactionData> rows) {
        return rows.stream().map(TransactionRestClientTest::toJson).collect(Collectors.joining(",", "[", "]"));
    }

    @Test
    void worksheetsTransactions_areMappedFieldByField_inOrder() {
        List<TransactionData> expected = transactions.sansarOnesWorksheet();
        transactionService.respond(200, toJsonArray(expected));

        List<TransactionData> result = client.fetchByWorksheet(SANSAR_ONE_WORKSHEET_ID);

        assertThat(result).usingRecursiveComparison()
                .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .isEqualTo(expected);
        assertThat(transactionService.lastPath()).isEqualTo("/internal/transactions");
        assertThat(transactionService.lastQuery()).isEqualTo("worksheetId=" + SANSAR_ONE_WORKSHEET_ID);
    }

    @Test
    @Tag("authz")
    void everyCall_carriesTheServiceToken() {
        transactionService.respond(200, "[]");

        client.fetchByWorksheet(SANSAR_ONE_WORKSHEET_ID);

        assertThat(transactionService.lastServiceToken()).isEqualTo(SERVICE_TOKEN);
    }

    @Test
    void worksheetWithNoTransactions_isAnEmptyList() {
        transactionService.respond(200, "[]");

        assertThat(client.fetchByWorksheet(SANSAR_ONE_WORKSHEET_ID)).isEmpty();
    }

    @Test
    void unknownCategory_failsTheCall_theDuplicatedEnumDiscipline() {
        transactionService.respond(200, toJsonArray(List.of(transactions.lunch())).replace("\"FOOD\"", "\"TRAVEL\""));

        assertThatThrownBy(() -> client.fetchByWorksheet(SANSAR_ONE_WORKSHEET_ID)).isInstanceOf(RestClientException.class);
    }

    @Test
    void transactionServiceError_500_propagates_soTheHandlerReturns503() {
        transactionService.respond(500, "{\"status\":500}");

        assertThatThrownBy(() -> client.fetchByWorksheet(SANSAR_ONE_WORKSHEET_ID)).isInstanceOf(RestClientException.class);
    }

    @Test
    void hungTransactionService_failsFast_atTheReadTimeout() {
        transactionService.respondSlowly(3_000, 200, "[]");

        long start = System.nanoTime();
        assertThatThrownBy(() -> client.fetchByWorksheet(SANSAR_ONE_WORKSHEET_ID)).isInstanceOf(RestClientException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - start).toMillis()).isLessThan(2_000);
    }

}
