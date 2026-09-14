package com.studentfinancetracker.csvService.Client.Worksheet;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.http.client.ClientHttpRequestFactory;

import java.time.Duration;
import java.util.Map;

/**
 * HTTP implementation of WorksheetClient, calling worksheetService on the internal port with the
 * service token.
 *
 * Calls:
 *   - GET /internal/worksheets/{id}: read a worksheet. A 404 becomes null, so a missing worksheet
 *     is reported to the client as 404 instead of 503.
 *   - POST /internal/worksheets: create a worksheet with source CSV_UPLOAD.
 *   - POST /internal/worksheets/{id}/save: mark a worksheet SAVED.
 *
 * Used by: CsvDataToObject, CsvImportService, CsvSaveService, through the WorksheetClient
 *          interface.
 * Uses: worksheetService's internal API (InternalWorksheetController).
 *
 * Notes:
 *   - Timeouts come from services.http.connect-timeout and services.http.read-timeout (3s and 5s by
 *     default), so a slow dependency fails the request instead of hanging it.
 *   - The bean name is explicit because several modules contain a class with this simple name.
 *   - Any failure other than that 404 propagates and reaches the client as 503.
 */
@Component("csvWorksheetRestClient")
public class WorksheetRestClient implements WorksheetClient {

    private final RestClient restClient;

    public WorksheetRestClient(@Value("${services.worksheet.base-url}") String baseUrl,
                               @Value("${security.service-token}") String serviceToken,
                               @Value("${services.http.connect-timeout:3s}") Duration connectTimeout,
                               @Value("${services.http.read-timeout:5s}") Duration readTimeout) {
        ClientHttpRequestFactory requestFactory = ClientHttpRequestFactoryBuilder.detect().build(
                HttpClientSettings.defaults()
                        .withConnectTimeout(connectTimeout)
                        .withReadTimeout(readTimeout));
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("X-Service-Token", serviceToken)
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public WorksheetData getWorksheet(Long id) {
        try {
            return restClient.get()
                    .uri("/internal/worksheets/{id}", id)
                    .retrieve()
                    .body(WorksheetData.class);
        } catch (HttpClientErrorException.NotFound e) {
            return null;
        }
    }

    @Override
    public WorksheetData createCsvUploadWorksheet(Long userId, String name) {
        return restClient.post()
                .uri("/internal/worksheets")
                .body(Map.of("userId", userId, "name", name, "source", "CSV_UPLOAD"))
                .retrieve()
                .body(WorksheetData.class);
    }

    @Override
    public void markSaved(Long worksheetId) {
        restClient.post()
                .uri("/internal/worksheets/{id}/save", worksheetId)
                .retrieve()
                .toBodilessEntity();
    }
}
