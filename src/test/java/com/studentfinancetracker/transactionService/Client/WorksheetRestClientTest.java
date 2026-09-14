package com.studentfinancetracker.transactionService.Client;

import com.studentfinancetracker.transactionService.TestData;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static com.studentfinancetracker.transactionService.TestData.MISSING_WORKSHEET_ID;
import static com.studentfinancetracker.transactionService.TestData.SANSAR_ONE_ID;
import static com.studentfinancetracker.transactionService.TestData.SANSAR_ONE_WORKSHEET_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests transactionService's WorksheetRestClient against a small fake worksheetService on
 * 127.0.0.1, built on Java's own HTTP server, with no Spring and no real worksheetService: it reads
 * the owner from the full worksheet JSON, sends the service token on every call, turns a 404 or an
 * empty body into no owner, lets a 500 propagate so the handler answers 503, and gives up at the
 * read timeout when worksheetService hangs.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - worksheetJson is the real worksheetService response shape; the client must read userId and
 *     ignore the other fields.
 *   - The read timeout is 500ms and the hung fake waits 3s, so the call must fail well before 2s.
 */
class WorksheetRestClientTest {

    private static final String SERVICE_TOKEN = "test-service-token";
    private static final Duration READ_TIMEOUT = Duration.ofMillis(500);

    private HttpServer fakeWorksheetService;
    private ExecutorService serverThreads;
    private WorksheetRestClient client;

    private volatile Responder responder;
    private volatile String lastPath;
    private volatile String lastServiceToken;

    @FunctionalInterface
    private interface Responder {
        void respond(HttpExchange exchange) throws IOException;
    }

    @BeforeEach
    void setUp() throws IOException {
        TestData.createTransactions();

        fakeWorksheetService = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        fakeWorksheetService.createContext("/", exchange -> {
            lastPath = exchange.getRequestURI().getPath();
            lastServiceToken = exchange.getRequestHeaders().getFirst("X-Service-Token");
            responder.respond(exchange);
        });
        serverThreads = Executors.newCachedThreadPool();
        fakeWorksheetService.setExecutor(serverThreads);
        fakeWorksheetService.start();

        String baseUrl = "http://127.0.0.1:" + fakeWorksheetService.getAddress().getPort();
        client = new WorksheetRestClient(baseUrl, SERVICE_TOKEN, Duration.ofSeconds(2), READ_TIMEOUT);
    }

    @AfterEach
    void tearDown() {
        fakeWorksheetService.stop(0);
        serverThreads.shutdownNow();
    }

    private static void send(HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        if (body.length > 0) {
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        }
        exchange.close();
    }

    private static String worksheetJson(Long worksheetId, Long ownerId) {
        return """
                {"id":%d,"userId":%d,"name":"SansarOne's Budget","status":"DRAFT","source":"FRESH",
                 "createdAt":"2026-01-15T12:00:00","updatedAt":"2026-01-15T12:00:00"}
                """.formatted(worksheetId, ownerId);
    }

    @Test
    void existingWorksheet_returnsItsOwner_fromTheFullResponseShape() {
        responder = exchange -> send(exchange, 200, worksheetJson(SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID));

        assertThat(client.ownerOf(SANSAR_ONE_WORKSHEET_ID)).isEqualTo(SANSAR_ONE_ID);
        assertThat(lastPath).isEqualTo("/internal/worksheets/" + SANSAR_ONE_WORKSHEET_ID);
    }

    @Test
    @Tag("authz")
    void everyCall_carriesTheServiceToken() {
        responder = exchange -> send(exchange, 200, worksheetJson(SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID));

        client.ownerOf(SANSAR_ONE_WORKSHEET_ID);

        assertThat(lastServiceToken).isEqualTo(SERVICE_TOKEN);
    }

    @Test
    void missingWorksheet_404_meansNoOwner() {
        responder = exchange -> send(exchange, 404,
                "{\"status\":404,\"error\":\"Not Found\",\"message\":\"Worksheet not found: " + MISSING_WORKSHEET_ID + "\"}");

        assertThat(client.ownerOf(MISSING_WORKSHEET_ID)).isNull();
    }

    @Test
    void emptySuccessBody_meansNoOwner() {
        responder = exchange -> send(exchange, 200, "");

        assertThat(client.ownerOf(SANSAR_ONE_WORKSHEET_ID)).isNull();
    }

    @Test
    void worksheetServiceError_500_propagates_soTheHandlerReturns503() {
        responder = exchange -> send(exchange, 500, "{\"status\":500}");

        assertThatThrownBy(() -> client.ownerOf(SANSAR_ONE_WORKSHEET_ID)).isInstanceOf(RestClientException.class);
    }

    @Test
    void hungWorksheetService_failsFast_atTheReadTimeout() {
        responder = exchange -> {
            try {
                Thread.sleep(3_000);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            send(exchange, 200, worksheetJson(SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID));
        };

        long start = System.nanoTime();
        assertThatThrownBy(() -> client.ownerOf(SANSAR_ONE_WORKSHEET_ID)).isInstanceOf(RestClientException.class);
        long elapsedMillis = Duration.ofNanos(System.nanoTime() - start).toMillis();

        assertThat(elapsedMillis).isLessThan(2_000);
    }

}
