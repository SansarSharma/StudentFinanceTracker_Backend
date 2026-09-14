package com.studentfinancetracker.authenticationService.Client;

import com.studentfinancetracker.authenticationService.Client.Event.EventRestClient;
import com.studentfinancetracker.testSupportService.FakeUpstream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;

import static com.studentfinancetracker.authenticationService.TestData.SERVICE_TOKEN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Tests authenticationService's EventRestClient against a fake systemService. Writing an audit
 * record must never break a login, so an error or a hanging event log is swallowed.
 *
 * Uses: TestData, FakeUpstream.
 */
class EventRestClientTest {

    private FakeUpstream systemService;
    private EventRestClient client;

    @BeforeEach
    void setUp() throws IOException {
        systemService = FakeUpstream.start();
        client = new EventRestClient(systemService.baseUrl(), SERVICE_TOKEN, Duration.ofSeconds(2), Duration.ofMillis(500));
    }

    @AfterEach
    void tearDown() {
        systemService.close();
    }

    @Test
    void failedLogin_isPostedWithANullUserId_andTheServiceToken() {
        systemService.respond(200, "{}");

        client.record("LOGIN_FAILED", null, "sansarone", "login failed (bad credentials)");

        assertThat(systemService.lastPath()).isEqualTo("/internal/events");
        assertThat(systemService.lastBody())
                .contains("\"eventType\":\"LOGIN_FAILED\"")
                .contains("\"actorUserId\":null")
                .contains("\"actorUsername\":\"sansarone\"");
        assertThat(systemService.lastServiceToken()).isEqualTo(SERVICE_TOKEN);
    }

    @Test
    void eventLogError_neverThrows() {
        systemService.respond(500, "{\"status\":500}");

        assertThatCode(() -> client.record("LOGIN_FAILED", null, "sansarone", "x")).doesNotThrowAnyException();
    }

    @Test
    void eventLogHang_givesUpAtTheTimeout_withoutThrowing() {
        systemService.respondSlowly(3_000, 200, "{}");

        long start = System.nanoTime();
        assertThatCode(() -> client.record("LOGIN_FAILED", null, "sansarone", "x")).doesNotThrowAnyException();

        assertThat(Duration.ofNanos(System.nanoTime() - start).toMillis()).isLessThan(2_000);
    }

}
