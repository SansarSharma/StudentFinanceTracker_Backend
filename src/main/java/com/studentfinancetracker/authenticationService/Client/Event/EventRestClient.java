package com.studentfinancetracker.authenticationService.Client.Event;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.http.client.ClientHttpRequestFactory;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * HTTP implementation of EventClient. Calls POST /internal/events on the internal port, sending the
 * service token. Every failure is caught and logged as a warning, so an unreachable audit log never
 * breaks a login or an account deletion.
 *
 * Used by: AuthService, AuthRateLimitGuard and AccountDeletionService, through the EventClient
 *          interface.
 * Uses: systemService's internal API (InternalEventController).
 *
 * Notes:
 *   - Timeouts come from services.http.connect-timeout and services.http.read-timeout (3s and 5s by
 *     default), so a slow dependency fails the request instead of hanging it.
 *   - The bean name is explicit because several modules contain a class with this simple name.
 */
@Component("authEventRestClient")
public class EventRestClient implements EventClient {

    private final RestClient restClient;
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(EventRestClient.class);

    public EventRestClient(@Value("${services.system.base-url}") String baseUrl,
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
    public void record(String eventType, Long actorUserId, String actorUsername, String message) {
        try {
            Map<String, Object> body = new HashMap<>();
            body.put("eventType", eventType);
            body.put("actorUserId", actorUserId);
            body.put("actorUsername", actorUsername);
            body.put("message", message);
            restClient.post().uri("/internal/events").body(body).retrieve().toBodilessEntity();
        } catch (Exception e) {
            log.warn("Audit event dropped ({}): event log unreachable - {}", eventType, e.toString());
        }
    }

}
