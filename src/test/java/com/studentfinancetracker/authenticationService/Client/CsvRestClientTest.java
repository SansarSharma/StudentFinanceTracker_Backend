package com.studentfinancetracker.authenticationService.Client;

import com.studentfinancetracker.authenticationService.Client.Csv.CsvRestClient;
import com.studentfinancetracker.authenticationService.TestData;
import com.studentfinancetracker.testSupportService.FakeUpstream;
import com.studentfinancetracker.testSupportService.Fixtures;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.time.Duration;

import static com.studentfinancetracker.authenticationService.TestData.SANSAR_ONE_ID;
import static com.studentfinancetracker.authenticationService.TestData.SERVICE_TOKEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests authenticationService's CsvRestClient against a fake csvService: the purge request for one
 * user with the service token, the deleted-row count, and a failing or hanging csvService failing
 * the call within the read timeout.
 *
 * Uses: TestData, Fixtures, FakeUpstream.
 *
 * Notes:
 *   - The purge runs twice per deletion, so a second call that finds nothing must still succeed:
 *     a count of 0 is a success, not an error.
 *   - Any failure must reach AccountDeletionService as an exception, so it can stop the deletion
 *     before the account is marked.
 *   - No other module has a CsvRestClient yet; the explicit bean name authCsvRestClient follows the
 *     rule for every RestClient bean, so a second one cannot collide later.
 */
class CsvRestClientTest {

    private FakeUpstream csvService;
    private CsvRestClient client;

    @BeforeEach
    void setUp() throws IOException {
        TestData.createAuthData();
        csvService = FakeUpstream.start();
        client = new CsvRestClient(csvService.baseUrl(), SERVICE_TOKEN, Duration.ofSeconds(2), Duration.ofMillis(500));
    }

    @AfterEach
    void tearDown() {
        csvService.close();
    }

    @Test
    @Tag("authz")
    void purgeStoredByUser_deletesThatUsersRows_withTheServiceToken_andReturnsTheCount() {
        csvService.respond(200, "{\"deleted\":3}");

        int deleted = client.purgeStoredByUser(SANSAR_ONE_ID);

        assertThat(deleted).isEqualTo(3);
        assertThat(csvService.lastMethod()).isEqualTo("DELETE");
        assertThat(csvService.lastPath()).isEqualTo("/internal/csv/stored");
        assertThat(csvService.lastQuery()).isEqualTo("userId=" + SANSAR_ONE_ID);
        assertThat(csvService.lastServiceToken()).isEqualTo(SERVICE_TOKEN);
    }

    @Test
    @Tag("authz")
    void purgeStoredByUser_sendsOnlyTheGivenId() {
        csvService.respond(200, "{\"deleted\":1}");

        client.purgeStoredByUser(Fixtures.OTHER_USER_ID);

        assertThat(csvService.lastQuery()).isEqualTo("userId=" + Fixtures.OTHER_USER_ID);
    }

    @Test
    void purgeStoredByUser_nothingLeftToDelete_isASuccess() {
        csvService.respond(200, "{\"deleted\":0}");

        assertThat(client.purgeStoredByUser(SANSAR_ONE_ID)).isZero();
    }

    @Test
    void purgeStoredByUser_400_propagates() {
        csvService.respond(400, "{\"status\":400}");

        assertThatThrownBy(() -> client.purgeStoredByUser(SANSAR_ONE_ID)).isInstanceOf(RestClientException.class);
    }

    @Test
    void csvServiceError_500_propagates_soTheDeletionStopsWith503() {
        csvService.respond(500, "{\"status\":500}");

        assertThatThrownBy(() -> client.purgeStoredByUser(SANSAR_ONE_ID)).isInstanceOf(RestClientException.class);
    }

    @Test
    void hungCsvService_failsFast_atTheReadTimeout() {
        csvService.respondSlowly(3_000, 200, "{\"deleted\":0}");

        long start = System.nanoTime();
        assertThatThrownBy(() -> client.purgeStoredByUser(SANSAR_ONE_ID)).isInstanceOf(RestClientException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - start).toMillis()).isLessThan(2_000);
    }

    @Test
    void theBean_hasAnExplicitName() {
        assertThat(CsvRestClient.class.getAnnotation(Component.class).value()).isEqualTo("authCsvRestClient");
    }

}
