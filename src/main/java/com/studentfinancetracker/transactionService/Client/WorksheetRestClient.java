package com.studentfinancetracker.transactionService.Client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.http.client.ClientHttpRequestFactory;

import java.time.Duration;

/**
 * HTTP implementation of WorksheetClient. Calls GET /internal/worksheets/{id} on the internal port,
 * sending the service token, and returns the owner's user id. A 404 becomes null. Any other failure
 * (timeout, refused connection, 5xx) propagates and reaches the client as 503.
 *
 * Used by: TransactionService, through the WorksheetClient interface.
 * Uses: worksheetService's internal API (InternalWorksheetController).
 *
 * Notes:
 *   - Timeouts come from services.http.connect-timeout and services.http.read-timeout (3s and 5s by
 *     default), so a slow dependency fails the request instead of hanging it.
 *   - The bean name is explicit because several modules contain a class with this simple name.
 */
@Component("transactionWorksheetRestClient")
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
   public Long ownerOf(Long worksheetId) {
       try {
           WorksheetData worksheet = restClient.get()
                   .uri("/internal/worksheets/{id}", worksheetId)
                   .retrieve()
                   .body(WorksheetData.class);
           return worksheet == null ? null : worksheet.userId();
       } catch (HttpClientErrorException.NotFound e) {
           return null;
       }
   }
}
