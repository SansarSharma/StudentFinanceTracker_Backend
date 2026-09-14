package com.studentfinancetracker.authenticationService.Client.Worksheet;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * HTTP implementation of WorksheetClient. Calls DELETE /internal/worksheets?userId= on the internal
 * port, sending the service token, and returns the number of worksheets deleted. Any failure
 * (timeout, refused connection, an error status) propagates; during an account deletion it stops
 * the deletion and reaches the client as 503.
 *
 * Used by: AccountDeletionService, through the WorksheetClient interface.
 * Uses: worksheetService's internal API (InternalWorksheetController).
 *
 * Notes:
 *   - Timeouts come from services.http.connect-timeout and services.http.read-timeout (3s and 5s by
 *     default), so a slow dependency fails the request instead of hanging it.
 *   - The bean name is explicit because several modules contain a class with this simple name.
 */
@Component("authWorksheetRestClient")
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
    public int purgeByUser(Long userId) {
        WorksheetPurgeData result = restClient.delete()
                .uri(uriBuilder -> uriBuilder
                        .path("/internal/worksheets")
                        .queryParam("userId", userId)
                        .build())
                .retrieve()
                .body(WorksheetPurgeData.class);
        return result == null ? 0 : result.deleted();
    }

}
