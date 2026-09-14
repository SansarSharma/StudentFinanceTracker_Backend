package com.studentfinancetracker.authenticationService.Client;

import com.studentfinancetracker.authenticationService.Client.Worksheet.WorksheetRestClient;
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
 * Tests authenticationService's WorksheetRestClient against a fake worksheetService: the purge
 * request for one user with the service token, the deleted-row count, and a failing or hanging
 * worksheetService failing the call within the read timeout.
 *
 * Uses: TestData, Fixtures, FakeUpstream.
 *
 * Notes:
 *   - The purge runs twice per deletion, so a second call that finds nothing must still succeed:
 *     a count of 0 is a success, not an error.
 *   - Any failure must reach AccountDeletionService as an exception, so it can stop the deletion
 *     before the account is marked.
 *   - The bean name authWorksheetRestClient keeps this class apart from the four other modules'
 *     WorksheetRestClient beans.
 */
class WorksheetRestClientTest {

    private FakeUpstream worksheetService;
    private WorksheetRestClient client;

    @BeforeEach
    void setUp() throws IOException {
        TestData.createAuthData();
        worksheetService = FakeUpstream.start();
        client = new WorksheetRestClient(worksheetService.baseUrl(), SERVICE_TOKEN, Duration.ofSeconds(2), Duration.ofMillis(500));
    }

    @AfterEach
    void tearDown() {
        worksheetService.close();
    }

    @Test
    @Tag("authz")
    void purgeByUser_deletesThatUsersRows_withTheServiceToken_andReturnsTheCount() {
        worksheetService.respond(200, "{\"deleted\":3}");

        int deleted = client.purgeByUser(SANSAR_ONE_ID);

        assertThat(deleted).isEqualTo(3);
        assertThat(worksheetService.lastMethod()).isEqualTo("DELETE");
        assertThat(worksheetService.lastPath()).isEqualTo("/internal/worksheets");
        assertThat(worksheetService.lastQuery()).isEqualTo("userId=" + SANSAR_ONE_ID);
        assertThat(worksheetService.lastServiceToken()).isEqualTo(SERVICE_TOKEN);
    }

    @Test
    @Tag("authz")
    void purgeByUser_sendsOnlyTheGivenId() {
        worksheetService.respond(200, "{\"deleted\":1}");

        client.purgeByUser(Fixtures.OTHER_USER_ID);

        assertThat(worksheetService.lastQuery()).isEqualTo("userId=" + Fixtures.OTHER_USER_ID);
    }

    @Test
    void purgeByUser_nothingLeftToDelete_isASuccess() {
        worksheetService.respond(200, "{\"deleted\":0}");

        assertThat(client.purgeByUser(SANSAR_ONE_ID)).isZero();
    }

    @Test
    void purgeByUser_400_propagates() {
        worksheetService.respond(400, "{\"status\":400}");

        assertThatThrownBy(() -> client.purgeByUser(SANSAR_ONE_ID)).isInstanceOf(RestClientException.class);
    }

    @Test
    void worksheetServiceError_500_propagates_soTheDeletionStopsWith503() {
        worksheetService.respond(500, "{\"status\":500}");

        assertThatThrownBy(() -> client.purgeByUser(SANSAR_ONE_ID)).isInstanceOf(RestClientException.class);
    }

    @Test
    void hungWorksheetService_failsFast_atTheReadTimeout() {
        worksheetService.respondSlowly(3_000, 200, "{\"deleted\":0}");

        long start = System.nanoTime();
        assertThatThrownBy(() -> client.purgeByUser(SANSAR_ONE_ID)).isInstanceOf(RestClientException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - start).toMillis()).isLessThan(2_000);
    }

    @Test
    void theBean_hasAnExplicitName() {
        assertThat(WorksheetRestClient.class.getAnnotation(Component.class).value()).isEqualTo("authWorksheetRestClient");
    }

}
