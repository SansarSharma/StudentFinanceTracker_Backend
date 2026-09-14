package com.studentfinancetracker.authenticationService.Client.Csv;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * HTTP implementation of CsvClient. Calls DELETE /internal/csv/stored?userId= on the internal port,
 * sending the service token, and returns the number of stored snapshots deleted. Any failure
 * (timeout, refused connection, an error status) propagates; during an account deletion it stops
 * the deletion and reaches the client as 503.
 *
 * Used by: AccountDeletionService, through the CsvClient interface.
 * Uses: csvService's internal API (InternalCsvController).
 *
 * Notes:
 *   - The base URL comes from services.csv.base-url, which defaults to the internal base URL like
 *     every other service.
 *   - Timeouts come from services.http.connect-timeout and services.http.read-timeout (3s and 5s by
 *     default), so a slow dependency fails the request instead of hanging it.
 *   - The bean name is explicit, like every other client, so a later client of the same simple name
 *     in another module cannot collide with it.
 */
@Component("authCsvRestClient")
public class CsvRestClient implements CsvClient {

    private final RestClient restClient;

    public CsvRestClient(@Value("${services.csv.base-url}") String baseUrl,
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
    public int purgeStoredByUser(Long userId) {
        CsvPurgeData result = restClient.delete()
                .uri(uriBuilder -> uriBuilder
                        .path("/internal/csv/stored")
                        .queryParam("userId", userId)
                        .build())
                .retrieve()
                .body(CsvPurgeData.class);
        return result == null ? 0 : result.deleted();
    }

}
