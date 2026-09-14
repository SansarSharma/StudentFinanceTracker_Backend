package com.studentfinancetracker.authenticationService.Client.Admin;

import com.studentfinancetracker.authenticationService.Exception.InvalidCredentialsException;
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
 * HTTP implementation of AdminClient. Calls POST /internal/admins/verify on the internal port,
 * sending the service token. A 401 becomes InvalidCredentialsException; any other failure
 * propagates and reaches the client as 503.
 *
 * Used by: AuthService, through the AdminClient interface.
 * Uses: adminService's internal API (InternalAdminController).
 *
 * Notes:
 *   - Timeouts come from services.http.connect-timeout and services.http.read-timeout (3s and 5s by
 *     default), so a slow dependency fails the request instead of hanging it.
 *   - The bean name is explicit because several modules contain a class with this simple name.
 */
@Component("authAdminRestClient")
public class AdminRestClient implements AdminClient {

    private final RestClient restClient;

    public AdminRestClient(@Value("${services.admin.base-url}") String baseUrl,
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
    public AdminData verify(String username, String password) {
        try {
            return restClient.post()
                    .uri("/internal/admins/verify")
                    .body(Map.of("username", username, "password", password))
                    .retrieve()
                    .body(AdminData.class);
        } catch (HttpClientErrorException.Unauthorized e) {
            throw new InvalidCredentialsException();
        }
    }

}
