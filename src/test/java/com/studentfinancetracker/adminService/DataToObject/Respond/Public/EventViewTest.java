package com.studentfinancetracker.adminService.DataToObject.Respond.Public;

import com.studentfinancetracker.adminService.Client.Event.EventData;
import com.studentfinancetracker.adminService.TestData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Locale;

import static com.studentfinancetracker.adminService.TestData.EVENT_TIME;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests EventView.from, the one response record with logic of its own: the shape of the feed line,
 * the New York time zone with a fixed US locale, the actor type taken from the event type prefix,
 * and the sanitizing of user-chosen usernames.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - Only the display line is sanitized. The structured fields are returned as stored, because
 *     they are the source of truth.
 */
@Tag("authz")
class EventViewTest {

    private TestData.Events events;

    @BeforeEach
    void setUp() {
        TestData.createAdminData();
        events = TestData.getAdminData().events();
    }

    @Test
    void line_hasTimestamp_actor_andMessage_inTheDocumentedShape() {
        EventData banned = events.userBanned();

        EventView view = EventView.from(banned);

        assertThat(view.line()).isEqualTo("[" + view.occurredAt() + "] userId=" + banned.actorUserId()
                + " username=" + banned.actorUsername() + " \u2014 " + banned.message());
    }

    @Test
    void eventWithNoUserId_showsOnlyTheUsername() {
        EventData loginFailed = events.loginFailed();

        EventView view = EventView.from(loginFailed);

        assertThat(view.line()).contains("] username=" + loginFailed.actorUsername() + " \u2014 ").doesNotContain("userId=");
    }

    @Test
    void timestamp_isShownInNewYorkTime_notUtc() {
        EventView view = EventView.from(events.userBanned());

        assertThat(EVENT_TIME.toString()).startsWith("2026-10-01");
        assertThat(view.occurredAt()).startsWith("2026-09-30 9:30 ");
    }

    @Test
    void timestamp_readsTheSame_whateverTheServersLocale() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.CANADA_FRENCH);

            assertThat(EventView.from(events.userBanned()).occurredAt()).isEqualTo("2026-09-30 9:30 PM EDT");
        } finally {
            Locale.setDefault(original);
        }
    }

    @ParameterizedTest
    @MethodSource("com.studentfinancetracker.adminService.TestData#actorTypes")
    void actorType_isDerivedFromTheEventTypePrefix(String eventType, String expectedActorType) {
        EventData event = new EventData(EVENT_TIME, eventType, null, "sansarone", "message");

        assertThat(EventView.from(event).actorType()).isEqualTo(expectedActorType);
    }

    @Test
    void scriptInAUsername_isHtmlEscapedInTheLine_butKeptRawInTheStructuredField() {
        EventData script = events.scriptUsername();

        EventView view = EventView.from(script);

        assertThat(view.line())
                .contains("&lt;script&gt;alert(&#39;x&#39;)&lt;/script&gt;")
                .doesNotContain("<script>");
        assertThat(view.actorUsername()).isEqualTo(script.actorUsername());
    }

    @Test
    void newlineInAUsername_cannotForgeASecondFeedLine() {
        EventView view = EventView.from(events.forgedLineUsername());

        assertThat(view.line()).doesNotContain("\n").doesNotContain("\r");
    }

    @Test
    void ampersands_areEscapedExactlyOnce() {
        EventView view = EventView.from(events.ampersandUsername());

        assertThat(view.line()).contains("username=a&amp;b &amp;lt;").doesNotContain("&amp;amp;");
    }

    @Test
    void doubleQuotes_areEscaped() {
        EventView view = EventView.from(new EventData(EVENT_TIME, "LOGIN_FAILED", null, "say \"hi\"", "message"));

        assertThat(view.line()).contains("username=say &quot;hi&quot;");
    }

    @Test
    void missingUsername_showsADash() {
        EventView view = EventView.from(events.noUsername());

        assertThat(view.line()).contains("username=-");
        assertThat(view.actorUsername()).isNull();
    }

    @Test
    void aUserNamedAdmin_isStillShownAsAUser_notAnAdmin() {
        EventView view = EventView.from(new EventData(EVENT_TIME, "LOGIN_FAILED", null, "admin", "message"));

        assertThat(view.actorType()).isEqualTo("USER");
    }

}
