package com.studentfinancetracker.analyticsService.Client;

import com.studentfinancetracker.analyticsService.Client.Worksheet.WorksheetRestClient;
import com.studentfinancetracker.testSupportService.FakeUpstream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.time.Duration;

import static com.studentfinancetracker.analyticsService.TestData.MISSING_WORKSHEET_ID;
import static com.studentfinancetracker.analyticsService.TestData.SANSAR_ONE_ID;
import static com.studentfinancetracker.analyticsService.TestData.SANSAR_ONE_WORKSHEET_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests analyticsService's WorksheetRestClient against a fake worksheetService that answers in
 * worksheetService's full JSON shape: the owner is read and the other fields are ignored, a 404 or
 * an empty body means no owner, and a failing or hanging worksheetService fails the call within the
 * read timeout.
 *
 * Uses: TestData, FakeUpstream.
 */
class WorksheetRestClientTest {

    private static final String SERVICE_TOKEN = "test-service-token";

    private FakeUpstream worksheetService;
    private WorksheetRestClient client;

    @BeforeEach
    void setUp() throws IOException {
        worksheetService = FakeUpstream.start();
        client = new WorksheetRestClient(worksheetService.baseUrl(), SERVICE_TOKEN,
                Duration.ofSeconds(2), Duration.ofMillis(500));
    }

    @AfterEach
    void tearDown() {
        worksheetService.close();
    }

    private static String worksheetJson(Long worksheetId, Long ownerId) {
        return """
                {"id":%d,"userId":%d,"name":"SansarOne's Budget","status":"DRAFT","source":"FRESH",
                 "createdAt":"2026-01-15T12:00:00","updatedAt":"2026-01-15T12:00:00"}
                """.formatted(worksheetId, ownerId);
    }

    @Test
    void existingWorksheet_returnsItsOwner() {
        worksheetService.respond(200, worksheetJson(SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID));

        assertThat(client.ownerOf(SANSAR_ONE_WORKSHEET_ID)).isEqualTo(SANSAR_ONE_ID);
        assertThat(worksheetService.lastPath()).isEqualTo("/internal/worksheets/" + SANSAR_ONE_WORKSHEET_ID);
    }

    @Test
    @Tag("authz")
    void everyCall_carriesTheServiceToken() {
        worksheetService.respond(200, worksheetJson(SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID));

        client.ownerOf(SANSAR_ONE_WORKSHEET_ID);

        assertThat(worksheetService.lastServiceToken()).isEqualTo(SERVICE_TOKEN);
    }

    @Test
    void missingWorksheet_404_meansNoOwner() {
        worksheetService.respond(404, "{\"status\":404,\"message\":\"Worksheet not found: " + MISSING_WORKSHEET_ID + "\"}");

        assertThat(client.ownerOf(MISSING_WORKSHEET_ID)).isNull();
    }

    @Test
    void emptySuccessBody_meansNoOwner() {
        worksheetService.respond(200, "");

        assertThat(client.ownerOf(SANSAR_ONE_WORKSHEET_ID)).isNull();
    }

    @Test
    void worksheetServiceError_500_propagates_soTheHandlerReturns503() {
        worksheetService.respond(500, "{\"status\":500}");

        assertThatThrownBy(() -> client.ownerOf(SANSAR_ONE_WORKSHEET_ID)).isInstanceOf(RestClientException.class);
    }

    @Test
    void hungWorksheetService_failsFast_atTheReadTimeout() {
        worksheetService.respondSlowly(3_000, 200, worksheetJson(SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID));

        long start = System.nanoTime();
        assertThatThrownBy(() -> client.ownerOf(SANSAR_ONE_WORKSHEET_ID)).isInstanceOf(RestClientException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - start).toMillis()).isLessThan(2_000);
    }

}
