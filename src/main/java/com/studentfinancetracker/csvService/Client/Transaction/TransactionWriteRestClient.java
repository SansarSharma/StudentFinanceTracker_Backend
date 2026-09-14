package com.studentfinancetracker.csvService.Client.Transaction;

import com.studentfinancetracker.csvService.Enums.TransactionCategory;
import com.studentfinancetracker.csvService.Enums.TransactionType;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.http.client.ClientHttpRequestFactory;

import java.time.Duration;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * HTTP implementation of TransactionWriteClient. Calls POST /internal/transactions on the internal
 * port, sending the service token and the owner's user id so the row is saved under the right
 * owner. Any failure propagates and reaches the client as 503.
 *
 * Used by: CsvImportService, through the TransactionWriteClient interface.
 * Uses: transactionService's internal API (InternalTransactionController).
 *
 * Notes:
 *   - Timeouts come from services.http.connect-timeout and services.http.read-timeout (3s and 5s by
 *     default), so a slow dependency fails the request instead of hanging it.
 *   - The bean name is explicit because several modules contain a class with this simple name.
 *   - The body is built as a HashMap because it must be able to carry a null description.
 */
@Component("csvTransactionWriteRestClient")
public class TransactionWriteRestClient implements TransactionWriteClient {

    private final RestClient restClient;

    public TransactionWriteRestClient(@Value("${services.transaction.base-url}") String baseUrl,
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
    public void createTransaction(Long worksheetId, Long userId, TransactionCategory category, TransactionType type,
                                  BigDecimal amount, LocalDate transactionDate, String description) {
        Map<String, Object> body = new HashMap<>();
        body.put("worksheetId", worksheetId);
        body.put("userId", userId);
        body.put("category", category.name());
        body.put("type", type.name());
        body.put("amount", amount);
        body.put("transactionDate", transactionDate.toString());
        body.put("description", description);
        restClient.post()
                .uri("/internal/transactions")
                .body(body)
                .retrieve()
                .toBodilessEntity();
    }
}
