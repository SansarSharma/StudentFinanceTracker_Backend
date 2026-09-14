package com.studentfinancetracker.systemService.Service;

import com.studentfinancetracker.systemService.TestData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Tests ActivityCollector, the in-memory request counters, with a fresh collector per test and no
 * database or Spring: requests are counted in total, per endpoint (method and path pattern) and per
 * status class; endpoints come back sorted; only statuses of 400 and above are kept as recent
 * errors, newest first and capped at 20; a snapshot is a frozen copy; and concurrent requests are
 * all counted.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - A recent error holds the path pattern, never the real URL: /worksheets/{id}, not
 *     /worksheets/99.
 *   - The cap of 20 applies only to the recent errors; the counters are never capped.
 */
class ActivityCollectorTest {

    private ActivityCollector collector;
    private TestData.Requests requests;

    @BeforeEach
    void setUp() {
        TestData.createSystemData();
        requests = TestData.getSystemData().requests();
        collector = new ActivityCollector();
    }

    private void record(TestData.Request request) {
        collector.record(request.method(), request.pathTemplate(), request.status());
    }

    @Test
    void freshCollector_hasAnEmptySnapshot() {
        ActivitySnapshot snapshot = collector.snapshot();

        assertThat(snapshot.totalRequests()).isZero();
        assertThat(snapshot.byEndpoint()).isEmpty();
        assertThat(snapshot.byStatusClass()).isEmpty();
        assertThat(snapshot.recentErrors()).isEmpty();
    }

    @Test
    void requests_areCountedInTotal_perEndpoint_andPerStatusClass() {
        record(requests.getOwnWorksheet());
        record(requests.getMissingWorksheet());
        record(requests.createTransaction());
        record(requests.chartsWhileAnalyticsDown());

        ActivitySnapshot snapshot = collector.snapshot();

        assertThat(snapshot.totalRequests()).isEqualTo(4);
        assertThat(snapshot.byEndpoint())
                .containsEntry("GET /worksheets/{id}", 2L)
                .containsEntry("POST /transactions", 1L)
                .containsEntry("GET /charts", 1L);
        assertThat(snapshot.byStatusClass())
                .containsEntry("2xx", 2L)
                .containsEntry("4xx", 1L)
                .containsEntry("5xx", 1L);
    }

    @Test
    void sameRoute_withDifferentMethods_countsSeparately() {
        collector.record("GET", "/transactions", 200);
        collector.record("POST", "/transactions", 200);

        assertThat(collector.snapshot().byEndpoint())
                .containsEntry("GET /transactions", 1L)
                .containsEntry("POST /transactions", 1L);
    }

    @Test
    void endpoints_comeBackSortedByName() {
        record(requests.createTransaction());
        record(requests.chartsWhileAnalyticsDown());
        record(requests.getOwnWorksheet());

        assertThat(collector.snapshot().byEndpoint().keySet())
                .containsExactly("GET /charts", "GET /worksheets/{id}", "POST /transactions");
    }

    @Test
    void onlyStatus400AndAbove_areKeptAsRecentErrors() {
        record(requests.getOwnWorksheet());
        record(requests.redirect());
        record(requests.getMissingWorksheet());
        record(requests.chartsWhileAnalyticsDown());

        assertThat(collector.snapshot().recentErrors()).extracting(ActivityError::status).containsExactly(503, 404);
        assertThat(collector.snapshot().byStatusClass()).containsEntry("3xx", 1L);
    }

    @Test
    void recentError_recordsMethodTemplateStatus_andAReadableTimestamp() {
        record(requests.getMissingWorksheet());

        ActivityError error = collector.snapshot().recentErrors().get(0);

        assertThat(error.method()).isEqualTo("GET");
        assertThat(error.path()).isEqualTo("/worksheets/{id}");
        assertThat(error.status()).isEqualTo(404);
        assertThatCode(() -> Instant.parse(error.timestamp())).doesNotThrowAnyException();
    }

    @Test
    void recentErrors_areCappedAt20_keepingTheNewest() {
        for (int i = 1; i <= 25; i++) {
            collector.record("GET", "/error/" + i, 500);
        }

        ActivitySnapshot snapshot = collector.snapshot();

        assertThat(snapshot.recentErrors()).hasSize(20);
        assertThat(snapshot.recentErrors().get(0).path()).isEqualTo("/error/25");
        assertThat(snapshot.recentErrors().get(19).path()).isEqualTo("/error/6");
        assertThat(snapshot.totalRequests()).isEqualTo(25);
    }

    @Test
    void aSnapshot_isAFrozenCopy_laterRequestsDoNotChangeIt() {
        record(requests.getMissingWorksheet());
        ActivitySnapshot before = collector.snapshot();

        record(requests.getMissingWorksheet());
        record(requests.chartsWhileAnalyticsDown());

        assertThat(before.totalRequests()).isEqualTo(1);
        assertThat(before.byEndpoint()).containsEntry("GET /worksheets/{id}", 1L).doesNotContainKey("GET /charts");
        assertThat(before.recentErrors()).hasSize(1);
        assertThat(collector.snapshot().totalRequests()).isEqualTo(3);
    }

    @Test
    void concurrentRequests_areAllCounted_noneLost() throws InterruptedException {
        int threads = 8;
        int requestsPerThread = 1_000;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);

        for (int t = 0; t < threads; t++) {
            pool.submit(() -> {
                start.await();
                for (int i = 0; i < requestsPerThread; i++) {
                    record(requests.getOwnWorksheet());
                }
                return null;
            });
        }
        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();

        assertThat(collector.snapshot().totalRequests()).isEqualTo(threads * requestsPerThread);
        assertThat(collector.snapshot().byEndpoint()).containsEntry("GET /worksheets/{id}", (long) threads * requestsPerThread);
    }

}
