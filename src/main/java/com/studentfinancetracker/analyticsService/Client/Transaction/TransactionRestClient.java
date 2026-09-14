package com.studentfinancetracker.analyticsService.Client.Transaction;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.http.client.ClientHttpRequestFactory;

import java.time.Duration;
import java.util.List;

/**
 * HTTP implementation of TransactionClient. Calls GET /internal/transactions?worksheetId= on the
 * internal port, sending the service token. Any failure propagates and reaches the client as 503.
 *
 * Used by: AnalyticsService, through the TransactionClient interface.
 * Uses: transactionService's internal API (InternalTransactionController).
 *
 * Notes:
 *   - Timeouts come from services.http.connect-timeout and services.http.read-timeout (3s and 5s by
 *     default), so a slow dependency fails the request instead of hanging it.
 *   - The bean name is explicit because several modules contain a class with this simple name.
 */
@Component("analyticsTransactionRestClient")
public class TransactionRestClient implements TransactionClient {

   private static final ParameterizedTypeReference<List<TransactionData>> LIST_OF_TRANSACTIONS =
           new ParameterizedTypeReference<>() {
           };

   private final RestClient restClient;

   public TransactionRestClient(@Value("${services.transaction.base-url}") String baseUrl,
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
   public List<TransactionData> fetchByWorksheet(Long worksheetId) {
       return restClient.get()
               .uri(uriBuilder -> uriBuilder
                       .path("/internal/transactions")
                       .queryParam("worksheetId", worksheetId)
                       .build())
               .retrieve()
               .body(LIST_OF_TRANSACTIONS);
   }
}
