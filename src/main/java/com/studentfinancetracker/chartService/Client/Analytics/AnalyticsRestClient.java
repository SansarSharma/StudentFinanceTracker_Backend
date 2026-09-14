package com.studentfinancetracker.chartService.Client.Analytics;

import com.studentfinancetracker.chartService.Enums.TimeGrouping;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.http.client.ClientHttpRequestFactory;
import java.time.Duration;

/**
 * HTTP implementation of AnalyticsClient. Calls GET /internal/analytics?worksheetId=&groupBy= on
 * the internal port, sending the service token. Any failure propagates and reaches the client as
 * 503.
 *
 * Used by: ChartService, through the AnalyticsClient interface.
 * Uses: analyticsService's internal API (InternalAnalyticsController).
 *
 * Notes:
 *   - Timeouts come from services.http.connect-timeout and services.http.read-timeout (3s and 5s by
 *     default), so a slow dependency fails the request instead of hanging it.
 *   - The bean name is explicit because several modules contain a class with this simple name.
 */
@Component("chartAnalyticsRestClient")
public class AnalyticsRestClient implements AnalyticsClient {

    private final RestClient restClient;

    public AnalyticsRestClient(@Value("${services.analytics.base-url}") String baseUrl,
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
    public AnalyticsData fetchAnalytics(Long worksheetId, TimeGrouping groupBy) {
        return restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/internal/analytics")
                        .queryParam("worksheetId", worksheetId)
                        .queryParam("groupBy", groupBy.name())
                        .build())
                .retrieve()
                .body(AnalyticsData.class);
    }
}
