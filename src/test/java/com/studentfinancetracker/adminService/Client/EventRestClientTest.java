package com.studentfinancetracker.adminService.Client;

import com.studentfinancetracker.adminService.Client.Event.EventData;
import com.studentfinancetracker.adminService.Client.Event.EventRestClient;
import com.studentfinancetracker.adminService.TestData;
import com.studentfinancetracker.testSupportService.FakeUpstream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests EventRestClient against a fake systemService. Writing to the audit log is best-effort and
 * never throws, so an unreachable log cannot block a moderation action. Reading the log reports a
 * failure, so an admin sees that the feed is unavailable.
 *
 * Uses: TestData, FakeUpstream.
 */
class EventRestClientTest {

    private static final String SERVICE_TOKEN = "test-service-token";

    private FakeUpstream systemService;
    private EventRestClient client;
    private TestData.Events events;

    @BeforeEach
    void setUp() throws IOException {
        TestData.createAdminData();
        events = TestData.getAdminData().events();
        systemService = FakeUpstream.start();
        client = new EventRestClient(systemService.baseUrl(), SERVICE_TOKEN, Duration.ofSeconds(2), Duration.ofMillis(500));
    }

    @AfterEach
    void tearDown() {
        systemService.close();
    }

    private void record(EventData event) {
        client.record(event.eventType(), event.actorUserId(), event.actorUsername(), event.message());
    }

    @Test
    @Tag("authz")
    void record_postsTheEvent_withTheServiceToken() {
        systemService.respond(200, "{}");
        EventData banned = events.userBanned();

        record(banned);

        assertThat(systemService.lastMethod()).isEqualTo("POST");
        assertThat(systemService.lastPath()).isEqualTo("/internal/events");
        assertThat(systemService.lastBody())
                .contains("\"eventType\":\"" + banned.eventType() + "\"")
                .contains("\"actorUserId\":" + banned.actorUserId())
                .contains("\"actorUsername\":\"" + banned.actorUsername() + "\"")
                .contains("\"message\":\"" + banned.message() + "\"");
        assertThat(systemService.lastServiceToken()).isEqualTo(SERVICE_TOKEN);
    }

    @Test
    void record_withNoUserId_sendsJsonNull() {
        systemService.respond(200, "{}");

        record(events.adminCreated());

        assertThat(systemService.lastBody()).contains("\"actorUserId\":null");
    }

    @Test
    void record_whenTheEventLogFails_neverThrows() {
        systemService.respond(500, "{\"status\":500}");

        assertThatCode(() -> record(events.userBanned())).doesNotThrowAnyException();
    }

    @Test
    void record_whenTheEventLogHangs_givesUpAtTheTimeout_withoutThrowing() {
        systemService.respondSlowly(3_000, 200, "{}");

        long start = System.nanoTime();
        assertThatCode(() -> record(events.userBanned())).doesNotThrowAnyException();

        assertThat(Duration.ofNanos(System.nanoTime() - start).toMillis()).isLessThan(2_000);
    }

    @Test
    void listRecent_mapsTheFeed() {
        EventData banned = events.userBanned();
        systemService.respond(200, """
                [{"occurredAt":"%s","eventType":"%s","actorUserId":%d,"actorUsername":"%s","message":"%s"}]
                """.formatted(banned.occurredAt(), banned.eventType(), banned.actorUserId(),
                banned.actorUsername(), banned.message()));

        List<EventData> result = client.listRecent();

        assertThat(result).containsExactly(banned);
        assertThat(systemService.lastMethod()).isEqualTo("GET");
        assertThat(systemService.lastPath()).isEqualTo("/internal/events");
    }

    @Test
    void listRecent_whenTheEventLogFails_propagates_soTheAdminSeesIt() {
        systemService.respond(500, "{\"status\":500}");

        assertThatThrownBy(() -> client.listRecent()).isInstanceOf(RestClientException.class);
    }

}
