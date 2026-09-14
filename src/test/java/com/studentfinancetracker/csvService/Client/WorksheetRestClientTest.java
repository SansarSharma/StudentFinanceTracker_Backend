package com.studentfinancetracker.csvService.Client;

import com.studentfinancetracker.csvService.Client.Worksheet.WorksheetData;
import com.studentfinancetracker.csvService.Client.Worksheet.WorksheetRestClient;
import com.studentfinancetracker.csvService.TestData;
import com.studentfinancetracker.testSupportService.FakeUpstream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.time.Duration;

import static com.studentfinancetracker.csvService.TestData.IMPORT_NAME;
import static com.studentfinancetracker.csvService.TestData.MISSING_WORKSHEET_ID;
import static com.studentfinancetracker.csvService.TestData.SANSAR_ONE_ID;
import static com.studentfinancetracker.csvService.TestData.SANSAR_ONE_WORKSHEET_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests csvService's WorksheetRestClient against a fake worksheetService for its three calls: read
 * a worksheet (a 404 becomes null), create a CSV_UPLOAD worksheet, and mark a worksheet SAVED; and
 * that a failing or hanging worksheetService fails the call within the read timeout.
 *
 * Uses: TestData, FakeUpstream.
 *
 * Notes:
 *   - Responses are built in worksheetService's full JSON shape, including the timestamps
 *     csvService does not read.
 */
class WorksheetRestClientTest {

    private static final String SERVICE_TOKEN = "test-service-token";

    private FakeUpstream worksheetService;
    private WorksheetRestClient client;
    private TestData.Worksheets worksheets;

    @BeforeEach
    void setUp() throws IOException {
        TestData.createCsvData();
        worksheets = TestData.getCsvData().worksheets();
        worksheetService = FakeUpstream.start();
        client = new WorksheetRestClient(worksheetService.baseUrl(), SERVICE_TOKEN,
                Duration.ofSeconds(2), Duration.ofMillis(500));
    }

    @AfterEach
    void tearDown() {
        worksheetService.close();
    }

    private static String toJson(WorksheetData worksheet) {
        return """
                {"id":%d,"userId":%d,"name":"%s","status":"%s","source":"%s",
                 "createdAt":"2026-01-15T12:00:00","updatedAt":"2026-01-15T12:00:00"}
                """.formatted(worksheet.id(), worksheet.userId(), worksheet.name(), worksheet.status(), worksheet.source());
    }

    @Test
    void getWorksheet_mapsEveryFieldCsvUses() {
        WorksheetData expected = worksheets.sansarOnesWorksheet();
        worksheetService.respond(200, toJson(expected));

        assertThat(client.getWorksheet(SANSAR_ONE_WORKSHEET_ID)).isEqualTo(expected);
        assertThat(worksheetService.lastMethod()).isEqualTo("GET");
        assertThat(worksheetService.lastPath()).isEqualTo("/internal/worksheets/" + SANSAR_ONE_WORKSHEET_ID);
    }

    @Test
    void getWorksheet_missing_404_returnsNull() {
        worksheetService.respond(404, "{\"status\":404,\"message\":\"Worksheet not found: " + MISSING_WORKSHEET_ID + "\"}");

        assertThat(client.getWorksheet(MISSING_WORKSHEET_ID)).isNull();
    }

    @Test
    void createCsvUploadWorksheet_postsOwnerNameAndSource_andReturnsTheNewWorksheet() {
        WorksheetData created = worksheets.importedWorksheet();
        worksheetService.respond(200, toJson(created));

        WorksheetData result = client.createCsvUploadWorksheet(SANSAR_ONE_ID, IMPORT_NAME);

        assertThat(result).isEqualTo(created);
        assertThat(worksheetService.lastMethod()).isEqualTo("POST");
        assertThat(worksheetService.lastPath()).isEqualTo("/internal/worksheets");
        assertThat(worksheetService.lastBody())
                .contains("\"userId\":" + SANSAR_ONE_ID)
                .contains("\"name\":\"" + IMPORT_NAME + "\"")
                .contains("\"source\":\"CSV_UPLOAD\"");
    }

    @Test
    void markSaved_postsToTheSaveEndpoint() {
        worksheetService.respond(200, toJson(worksheets.sansarOnesWorksheet()));

        client.markSaved(SANSAR_ONE_WORKSHEET_ID);

        assertThat(worksheetService.lastMethod()).isEqualTo("POST");
        assertThat(worksheetService.lastPath()).isEqualTo("/internal/worksheets/" + SANSAR_ONE_WORKSHEET_ID + "/save");
    }

    @Test
    @Tag("authz")
    void everyCall_carriesTheServiceToken() {
        worksheetService.respond(200, toJson(worksheets.sansarOnesWorksheet()));

        client.markSaved(SANSAR_ONE_WORKSHEET_ID);

        assertThat(worksheetService.lastServiceToken()).isEqualTo(SERVICE_TOKEN);
    }

    @Test
    void markSavedFailure_500_propagates() {
        worksheetService.respond(500, "{\"status\":500}");

        assertThatThrownBy(() -> client.markSaved(SANSAR_ONE_WORKSHEET_ID)).isInstanceOf(RestClientException.class);
    }

    @Test
    void hungWorksheetService_failsFast_atTheReadTimeout() {
        worksheetService.respondSlowly(3_000, 200, toJson(worksheets.sansarOnesWorksheet()));

        long start = System.nanoTime();
        assertThatThrownBy(() -> client.getWorksheet(SANSAR_ONE_WORKSHEET_ID)).isInstanceOf(RestClientException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - start).toMillis()).isLessThan(2_000);
    }

}
