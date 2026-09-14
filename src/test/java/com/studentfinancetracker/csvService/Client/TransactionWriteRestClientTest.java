package com.studentfinancetracker.csvService.Client;

import com.studentfinancetracker.csvService.Client.Transaction.TransactionData;
import com.studentfinancetracker.csvService.Client.Transaction.TransactionWriteRestClient;
import com.studentfinancetracker.csvService.TestData;
import com.studentfinancetracker.testSupportService.FakeUpstream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.time.Duration;

import static com.studentfinancetracker.csvService.TestData.IMPORTED_WORKSHEET_ID;
import static com.studentfinancetracker.csvService.TestData.SANSAR_ONE_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests csvService's TransactionWriteRestClient against a fake transactionService: each imported
 * row is posted to the internal endpoint with every field and the owner, a missing description is
 * sent as JSON null, and a refused or hanging write fails the call.
 *
 * Uses: TestData, FakeUpstream.
 *
 * Notes:
 *   - The client builds the body as a HashMap because Map.of would reject the null description.
 */
class TransactionWriteRestClientTest {

    private static final String SERVICE_TOKEN = "test-service-token";

    private FakeUpstream transactionService;
    private TransactionWriteRestClient client;
    private TestData.Transactions transactions;

    @BeforeEach
    void setUp() throws IOException {
        TestData.createCsvData();
        transactions = TestData.getCsvData().transactions();
        transactionService = FakeUpstream.start();
        client = new TransactionWriteRestClient(transactionService.baseUrl(), SERVICE_TOKEN,
                Duration.ofSeconds(2), Duration.ofMillis(500));
    }

    @AfterEach
    void tearDown() {
        transactionService.close();
    }

    private void write(TransactionData row) {
        client.createTransaction(IMPORTED_WORKSHEET_ID, SANSAR_ONE_ID, row.category(), row.type(),
                row.amount(), row.transactionDate(), row.description());
    }

    @Test
    void row_isPostedToTheInternalEndpoint_withEveryField_andTheOwner() {
        transactionService.respond(200, "{}");
        TransactionData lunch = transactions.lunch();

        write(lunch);

        assertThat(transactionService.lastMethod()).isEqualTo("POST");
        assertThat(transactionService.lastPath()).isEqualTo("/internal/transactions");
        assertThat(transactionService.lastBody())
                .contains("\"worksheetId\":" + IMPORTED_WORKSHEET_ID)
                .contains("\"userId\":" + SANSAR_ONE_ID)
                .contains("\"category\":\"" + lunch.category() + "\"")
                .contains("\"type\":\"" + lunch.type() + "\"")
                .contains("\"amount\":" + lunch.amount().toPlainString())
                .contains("\"transactionDate\":\"" + lunch.transactionDate() + "\"")
                .contains("\"description\":\"" + lunch.description() + "\"");
    }

    @Test
    void missingDescription_isSentAsJsonNull_notDropped() {
        transactionService.respond(200, "{}");

        write(transactions.noDescription());

        assertThat(transactionService.lastBody()).contains("\"description\":null");
    }

    @Test
    @Tag("authz")
    void everyWrite_carriesTheServiceToken() {
        transactionService.respond(200, "{}");

        write(transactions.lunch());

        assertThat(transactionService.lastServiceToken()).isEqualTo(SERVICE_TOKEN);
    }

    @Test
    void rejectedWrite_400_propagates() {
        transactionService.respond(400, "{\"status\":400,\"message\":\"Invalid reference\"}");

        assertThatThrownBy(() -> write(transactions.lunch())).isInstanceOf(RestClientException.class);
    }

    @Test
    void hungTransactionService_failsFast_atTheReadTimeout() {
        transactionService.respondSlowly(3_000, 200, "{}");

        long start = System.nanoTime();
        assertThatThrownBy(() -> write(transactions.lunch())).isInstanceOf(RestClientException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - start).toMillis()).isLessThan(2_000);
    }

}
