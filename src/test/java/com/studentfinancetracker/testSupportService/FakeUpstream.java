package com.studentfinancetracker.testSupportService;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A small fake upstream service on 127.0.0.1, built on Java's own HTTP server, for the client
 * tests: no Spring and no real service.
 *
 * Flow:
 *   1. start: open the server on a free port; baseUrl gives its address.
 *   2. respond sets the status and JSON body of the next response (an empty body sends no content);
 *      respondSlowly does the same but waits first, for read-timeout tests.
 *   3. The client under test makes its call.
 *   4. lastMethod, lastPath, lastQuery, lastBody and lastServiceToken read back what the client
 *      sent. lastBody is an empty string for a GET.
 *   5. close stops the server and its threads.
 *
 * Used by: the client tests of adminService, analyticsService, authenticationService, chartService
 *          and csvService. transactionService's WorksheetRestClientTest runs its own fake server
 *          instead.
 *
 * Notes:
 *   - It imports nothing from any module, so every module's tests can share it.
 */
public final class FakeUpstream implements AutoCloseable {

    private final HttpServer server;
    private final ExecutorService threads;

    private volatile int status = 200;
    private volatile String body = "";
    private volatile long delayMillis = 0;

    private volatile String lastMethod;
    private volatile String lastPath;
    private volatile String lastQuery;
    private volatile String lastBody;
    private volatile String lastServiceToken;

    private FakeUpstream(HttpServer server, ExecutorService threads) {
        this.server = server;
        this.threads = threads;
    }

    public static FakeUpstream start() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        ExecutorService threads = Executors.newCachedThreadPool();
        FakeUpstream upstream = new FakeUpstream(server, threads);
        server.createContext("/", upstream::handle);
        server.setExecutor(threads);
        server.start();
        return upstream;
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public void respond(int status, String jsonBody) {
        this.delayMillis = 0;
        this.status = status;
        this.body = jsonBody;
    }

    public void respondSlowly(long delayMillis, int status, String jsonBody) {
        respond(status, jsonBody);
        this.delayMillis = delayMillis;
    }

    public String lastMethod() {
        return lastMethod;
    }

    public String lastPath() {
        return lastPath;
    }

    public String lastQuery() {
        return lastQuery;
    }

    public String lastBody() {
        return lastBody;
    }

    public String lastServiceToken() {
        return lastServiceToken;
    }

    private void handle(HttpExchange exchange) throws IOException {
        lastMethod = exchange.getRequestMethod();
        lastPath = exchange.getRequestURI().getPath();
        lastQuery = exchange.getRequestURI().getQuery();
        lastBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        lastServiceToken = exchange.getRequestHeaders().getFirst("X-Service-Token");
        if (delayMillis > 0) {
            try {
                Thread.sleep(delayMillis);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        }
        exchange.close();
    }

    @Override
    public void close() {
        server.stop(0);
        threads.shutdownNow();
    }

}
