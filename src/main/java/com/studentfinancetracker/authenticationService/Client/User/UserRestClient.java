package com.studentfinancetracker.authenticationService.Client.User;

import com.studentfinancetracker.authenticationService.Exception.IncorrectPasswordException;
import com.studentfinancetracker.authenticationService.Exception.InvalidCredentialsException;
import com.studentfinancetracker.authenticationService.Exception.RegistrationFailedException;
import com.studentfinancetracker.authenticationService.Exception.ErrorResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Map;

/**
 * HTTP implementation of UserClient, calling userService on the internal port with the service
 * token.
 *
 * Calls:
 *   - POST /internal/users: register. A 400 becomes RegistrationFailedException carrying
 *     userService's own message (name taken, invalid name, ...).
 *   - POST /internal/users/verify: check credentials. A 401 becomes InvalidCredentialsException.
 *   - GET /internal/users/{id}: read a user. A 404 becomes null.
 *   - POST /internal/users/{id}/password-check: check the password a signed-in user re-entered
 *     before deleting their account. A 401 becomes IncorrectPasswordException.
 *   - POST /internal/users/{id}/delete: mark the account deleted (a tombstone).
 *
 * Used by: AuthService, AccountStateCache and AccountDeletionService, through the UserClient
 *          interface.
 * Uses: userService's internal API (InternalUserController).
 *
 * Notes:
 *   - Connect and read timeouts are fixed at 2 seconds, shorter than the other clients, because the
 *     read by id sits on the path of every authenticated user request: a slow userService must fail
 *     fast instead of stalling everything.
 *   - Any other failure propagates. For register and login it reaches the client as 503; for the
 *     read by id, AccountStateCache falls back to the last known state.
 *   - The bean name is explicit because several modules contain a class with this simple name.
 */
@Component("authUserRestClient")
public class UserRestClient implements UserClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(2);

    private final RestClient restClient;

    public UserRestClient(@Value("${services.user.base-url}") String baseUrl,
                          @Value("${security.service-token}") String serviceToken) {
        ClientHttpRequestFactory requestFactory = ClientHttpRequestFactoryBuilder.detect().build(
                HttpClientSettings.defaults()
                        .withConnectTimeout(CONNECT_TIMEOUT)
                        .withReadTimeout(READ_TIMEOUT));
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("X-Service-Token", serviceToken)
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public UserData register(String username, String password) {
        try {
            return restClient.post()
                    .uri("/internal/users")
                    .body(Map.of("username", username, "password", password))
                    .retrieve()
                    .body(UserData.class);
        } catch (HttpClientErrorException.BadRequest e) {
            throw new RegistrationFailedException(reasonFrom(e));
        }
    }

    @Override
    public UserData verify(String username, String password) {
        try {
            return restClient.post()
                    .uri("/internal/users/verify")
                    .body(Map.of("username", username, "password", password))
                    .retrieve()
                    .body(UserData.class);
        } catch (HttpClientErrorException.Unauthorized e) {
            throw new InvalidCredentialsException();
        }
    }

    @Override
    public UserData fetchById(Long userId) {
        try {
            return restClient.get()
                    .uri("/internal/users/{id}", userId)
                    .retrieve()
                    .body(UserData.class);
        } catch (HttpClientErrorException.NotFound e) {
            return null;
        }
    }

    @Override
    public UserData checkPassword(Long userId, String password) {
        try {
            return restClient.post()
                    .uri("/internal/users/{id}/password-check", userId)
                    .body(Map.of("password", password))
                    .retrieve()
                    .body(UserData.class);
        } catch (HttpClientErrorException.Unauthorized e) {
            throw new IncorrectPasswordException();
        }
    }

    @Override
    public UserData markDeleted(Long userId) {
        return restClient.post()
                .uri("/internal/users/{id}/delete", userId)
                .retrieve()
                .body(UserData.class);
    }

    private String reasonFrom(HttpClientErrorException e) {
        try {
            ErrorResponse body = e.getResponseBodyAs(ErrorResponse.class);
            if (body != null && body.message() != null && !body.message().isBlank()) {
                return body.message();
            }
        } catch (Exception ignored) {
        }
        return "Registration failed — check the username and password.";
    }

}
