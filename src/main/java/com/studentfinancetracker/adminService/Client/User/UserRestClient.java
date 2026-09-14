package com.studentfinancetracker.adminService.Client.User;

import com.studentfinancetracker.adminService.Enums.AccountState;
import com.studentfinancetracker.adminService.Exception.UserAccountDeletedException;
import com.studentfinancetracker.adminService.Exception.UserNotFoundException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.http.client.ClientHttpRequestFactory;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * HTTP implementation of UserClient, calling userService on the internal port with the service
 * token.
 *
 * Calls:
 *   - PATCH /internal/users/{id}/state: set the account state.
 *   - GET /internal/users: list all users.
 *   - GET /internal/users/{id}: read one user.
 *
 * Used by: AdminService, through the UserClient interface.
 * Uses: userService's internal API (InternalUserController).
 *
 * Notes:
 *   - A 404 for a single user becomes UserNotFoundException, so the admin panel answers 404 as
 *     well.
 *   - A 409 from the state change means the user deleted their account; it becomes
 *     UserAccountDeletedException, so the admin panel answers 409 instead of 503.
 *   - Any other failure propagates and reaches the client as 503.
 *   - Timeouts come from services.http.connect-timeout and services.http.read-timeout (3s and 5s by
 *     default), so a slow dependency fails the request instead of hanging it.
 *   - The bean name is explicit because several modules contain a class with this simple name.
 */
@Component("adminUserRestClient")
public class UserRestClient implements UserClient {

   private static final ParameterizedTypeReference<List<UserData>> LIST_OF_USERS =
           new ParameterizedTypeReference<>() {
           };

   private final RestClient restClient;

   public UserRestClient(@Value("${services.user.base-url}") String baseUrl,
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
   public UserData setState(Long userId, AccountState state) {
       try {
           return restClient.patch()
                   .uri("/internal/users/{id}/state", userId)
                   .body(Map.of("state", state.name()))
                   .retrieve()
                   .body(UserData.class);
       } catch (HttpClientErrorException.NotFound e) {
           throw new UserNotFoundException(userId);
       } catch (HttpClientErrorException.Conflict e) {
           throw new UserAccountDeletedException(userId);
       }
   }

   @Override
   public List<UserData> listUsers() {
       return restClient.get()
               .uri("/internal/users")
               .retrieve()
               .body(LIST_OF_USERS);
   }

   @Override
   public UserData getUser(Long userId) {
       try {
           return restClient.get()
                   .uri("/internal/users/{id}", userId)
                   .retrieve()
                   .body(UserData.class);
       } catch (HttpClientErrorException.NotFound e) {
           throw new UserNotFoundException(userId);
       }
   }

}
