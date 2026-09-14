package com.studentfinancetracker.authenticationService.RateLimit;

import com.studentfinancetracker.testSupportService.MutableClock;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.Map;

import static com.studentfinancetracker.authenticationService.TestData.CLIENT_IP;
import static com.studentfinancetracker.authenticationService.TestData.OTHER_IP;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests LoginFailureTracker with a clock moved by hand and small numbers: 10 failures within 15
 * minutes, at most 3 counted from one source, then a 15-minute cooldown, so at least four different
 * sources are needed to start one.
 *
 * Uses: TestData, MutableClock.
 *
 * Notes:
 *   - failFrom records the same number of failures from each of several sources and returns how
 *     many of them started a cooldown. startCooldown starts one from four fresh sources (3 + 3 + 3
 *     + 1).
 *   - An address the owner logged in from is not held by the cooldown, so the owner can still sign
 *     in while the account is under attack.
 *   - One IPv6 host owns a whole /64 network, so a /64 counts as one source.
 *   - Account names are chosen by the caller, so idle accounts must be released.
 *   - Sources are documentation-range addresses (RFC 5737).
 */
@Tag("authz")
class LoginFailureTrackerTest {

    private static final String ACCOUNT = "user-login:sansarone";
    private static final String OTHER_ACCOUNT = "user-login:sansartwo";
    private static final Duration WINDOW = Duration.ofMinutes(15);
    private static final Duration COOLDOWN = Duration.ofMinutes(15);
    private static final RateLimitProperties.Lockout LOCKOUT = new RateLimitProperties.Lockout(10, 3, WINDOW, COOLDOWN);

    private MutableClock clock;
    private LoginFailureTracker tracker;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        tracker = new LoginFailureTracker(clock);
    }

    private static String source(int i) {
        return "192.0.2." + i;
    }

    private int failFrom(String account, int firstSource, int sources, int perSource) {
        int started = 0;
        for (int s = 0; s < sources; s++) {
            for (int f = 0; f < perSource; f++) {
                if (tracker.recordFailure(account, source(firstSource + s), LOCKOUT)) {
                    started++;
                }
            }
        }
        return started;
    }

    private void startCooldown(String account) {
        assertThat(failFrom(account, 100, 3, 3)).isZero();
        assertThat(tracker.recordFailure(account, source(103), LOCKOUT)).as("the 10th failure starts it").isTrue();
    }

    @SuppressWarnings("unchecked")
    private int accountsHeld() {
        return ((Map<String, ?>) ReflectionTestUtils.getField(tracker, "accounts")).size();
    }

    @Nested
    class Counting {

        @Test
        void oneSource_neverStartsACooldown_howeverManyTimesItFails() {
            for (int i = 0; i < 1_000; i++) {
                assertThat(tracker.recordFailure(ACCOUNT, OTHER_IP, LOCKOUT)).isFalse();
            }

            assertThat(tracker.cooldownSecondsRemaining(ACCOUNT, CLIENT_IP)).isZero();
        }

        @Test
        void failuresFromEnoughSources_startACooldown_onExactlyTheThresholdFailure() {
            assertThat(failFrom(ACCOUNT, 100, 3, 3)).isZero();
            assertThat(tracker.cooldownSecondsRemaining(ACCOUNT, CLIENT_IP)).isZero();

            assertThat(tracker.recordFailure(ACCOUNT, source(103), LOCKOUT)).isTrue();

            assertThat(tracker.cooldownSecondsRemaining(ACCOUNT, CLIENT_IP)).isEqualTo(COOLDOWN.toSeconds());
        }

        @Test
        void failuresBeyondASourcesCap_doNotCount() {
            failFrom(ACCOUNT, 100, 3, 50);

            assertThat(tracker.cooldownSecondsRemaining(ACCOUNT, CLIENT_IP)).isZero();
        }

        @Test
        void onlyTheFailureThatStartsTheCooldown_reportsIt_soItIsAuditedOnce() {
            startCooldown(ACCOUNT);

            assertThat(failFrom(ACCOUNT, 0, 20, 3)).isZero();
        }

        @Test
        void failuresDuringACooldown_areNotCounted_soTheCooldownDoesNotGrow() {
            startCooldown(ACCOUNT);
            failFrom(ACCOUNT, 0, 20, 3);

            clock.advance(COOLDOWN);

            assertThat(tracker.cooldownSecondsRemaining(ACCOUNT, CLIENT_IP)).isZero();
        }

        @Test
        void accountsAreCountedSeparately() {
            startCooldown(ACCOUNT);

            assertThat(tracker.cooldownSecondsRemaining(OTHER_ACCOUNT, CLIENT_IP)).isZero();
        }

        @Test
        void aNameNoOneHasFailedOn_hasNoCooldown_andIsNotEvenTracked() {
            assertThat(tracker.cooldownSecondsRemaining("user-login:no_such_user", CLIENT_IP)).isZero();
            assertThat(accountsHeld()).isZero();
        }
    }

    @Nested
    class Window {

        @Test
        void failuresOlderThanTheWindow_areForgotten() {
            failFrom(ACCOUNT, 100, 3, 3);
            clock.advance(WINDOW);

            assertThat(tracker.recordFailure(ACCOUNT, source(103), LOCKOUT)).as("a fresh window: 1 of 10").isFalse();
            assertThat(tracker.cooldownSecondsRemaining(ACCOUNT, CLIENT_IP)).isZero();
        }

        @Test
        void justInsideTheWindow_failuresStillAddUp() {
            failFrom(ACCOUNT, 100, 3, 3);
            clock.advance(WINDOW.minusMillis(1));

            assertThat(tracker.recordFailure(ACCOUNT, source(103), LOCKOUT)).isTrue();
        }
    }

    @Nested
    class Cooldown {

        @Test
        void lastsExactlyTheCooldownPeriod_andIsNeverReportedAsZeroWhileItRuns() {
            startCooldown(ACCOUNT);

            clock.advance(COOLDOWN.minusMillis(1));
            assertThat(tracker.cooldownSecondsRemaining(ACCOUNT, CLIENT_IP)).isEqualTo(1);

            clock.advance(Duration.ofMillis(1));
            assertThat(tracker.cooldownSecondsRemaining(ACCOUNT, CLIENT_IP)).isZero();
        }

        @Test
        void afterACooldown_theAccountStartsAgainFromZero() {
            startCooldown(ACCOUNT);
            clock.advance(COOLDOWN);

            assertThat(failFrom(ACCOUNT, 100, 3, 3)).isZero();
            assertThat(tracker.recordFailure(ACCOUNT, source(103), LOCKOUT)).isTrue();
        }

        @Test
        void clockSetBack_neverStretchesACooldownPastOnePeriod() {
            startCooldown(ACCOUNT);

            clock.advance(Duration.ofHours(-1));

            assertThat(tracker.cooldownSecondsRemaining(ACCOUNT, CLIENT_IP)).isEqualTo(COOLDOWN.toSeconds());
        }
    }

    @Nested
    class TrustedSources {

        @Test
        void anAddressTheOwnerLoggedInFrom_isNotHeld() {
            tracker.recordSuccess(ACCOUNT, CLIENT_IP, LOCKOUT);
            startCooldown(ACCOUNT);

            assertThat(tracker.cooldownSecondsRemaining(ACCOUNT, CLIENT_IP)).isZero();
            assertThat(tracker.cooldownSecondsRemaining(ACCOUNT, OTHER_IP)).isEqualTo(COOLDOWN.toSeconds());
        }

        @Test
        void trustBelongsToOneAccount() {
            tracker.recordSuccess(OTHER_ACCOUNT, CLIENT_IP, LOCKOUT);
            startCooldown(ACCOUNT);

            assertThat(tracker.cooldownSecondsRemaining(ACCOUNT, CLIENT_IP)).isEqualTo(COOLDOWN.toSeconds());
        }

        @Test
        void trustExpiresAfter30Days() {
            tracker.recordSuccess(ACCOUNT, CLIENT_IP, LOCKOUT);
            clock.advance(Duration.ofDays(30));
            startCooldown(ACCOUNT);

            assertThat(tracker.cooldownSecondsRemaining(ACCOUNT, CLIENT_IP)).isEqualTo(COOLDOWN.toSeconds());
        }

        @Test
        void onlyTheFiveMostRecentAddressesAreTrusted() {
            for (int i = 0; i < 6; i++) {
                tracker.recordSuccess(ACCOUNT, source(i), LOCKOUT);
            }
            startCooldown(ACCOUNT);

            assertThat(tracker.cooldownSecondsRemaining(ACCOUNT, source(0))).as("oldest, pushed out").isPositive();
            assertThat(tracker.cooldownSecondsRemaining(ACCOUNT, source(1))).isZero();
            assertThat(tracker.cooldownSecondsRemaining(ACCOUNT, source(5))).isZero();
        }

        @Test
        void aSuccessfulLogin_doesNotEndTheCooldownForAnyoneElse() {
            startCooldown(ACCOUNT);

            tracker.recordSuccess(ACCOUNT, CLIENT_IP, LOCKOUT);

            assertThat(tracker.cooldownSecondsRemaining(ACCOUNT, CLIENT_IP)).isZero();
            assertThat(tracker.cooldownSecondsRemaining(ACCOUNT, OTHER_IP)).isEqualTo(COOLDOWN.toSeconds());
        }
    }

    @Nested
    class Sources {

        @Test
        void anIpv4Address_isItsOwnSource() {
            assertThat(LoginFailureTracker.sourceOf(CLIENT_IP)).isEqualTo(CLIENT_IP);
        }

        @Test
        void ipv6AddressesInOne64_areOneSource() {
            assertThat(LoginFailureTracker.sourceOf("2001:db8:1:2::1")).isEqualTo("2001:db8:1:2::/64");
            assertThat(LoginFailureTracker.sourceOf("2001:db8:1:2:ffff:ffff:ffff:fffe")).isEqualTo("2001:db8:1:2::/64");
        }

        @Test
        void ipv6AddressesInDifferent64s_areDifferentSources() {
            assertThat(LoginFailureTracker.sourceOf("2001:db8:1:3::1")).isEqualTo("2001:db8:1:3::/64");
        }

        @Test
        void anIpv4MappedIpv6Address_isTheIpv4Address() {
            assertThat(LoginFailureTracker.sourceOf("::ffff:192.0.2.1")).isEqualTo("192.0.2.1");
        }

        @Test
        void nullStaysNull() {
            assertThat(LoginFailureTracker.sourceOf(null)).isNull();
        }

        @Test
        void oneIpv6Host_rotatingThroughIts64_cannotStartACooldown() {
            for (int i = 1; i <= 1_000; i++) {
                assertThat(tracker.recordFailure(ACCOUNT, "2001:db8:1:2::" + Integer.toHexString(i), LOCKOUT)).isFalse();
            }

            assertThat(tracker.cooldownSecondsRemaining(ACCOUNT, CLIENT_IP)).isZero();
        }
    }

    @Nested
    class Eviction {

        @Test
        void idleAccounts_areReleased() {
            for (int i = 0; i < 100; i++) {
                tracker.recordFailure("user-login:sprayed_" + i, OTHER_IP, LOCKOUT);
            }
            assertThat(accountsHeld()).isEqualTo(100);

            clock.advance(WINDOW.plusMinutes(1));
            tracker.cooldownSecondsRemaining(ACCOUNT, CLIENT_IP);

            assertThat(accountsHeld()).isZero();
        }

        @Test
        void accountsInACooldown_orWithATrustedAddress_areKept() {
            tracker.recordFailure("user-login:sprayed", OTHER_IP, LOCKOUT);
            clock.advance(Duration.ofMinutes(14));
            startCooldown(ACCOUNT);
            tracker.recordSuccess(OTHER_ACCOUNT, CLIENT_IP, LOCKOUT);
            clock.advance(Duration.ofMinutes(2));

            tracker.cooldownSecondsRemaining(ACCOUNT, CLIENT_IP);

            assertThat(accountsHeld()).isEqualTo(2);
        }
    }

}
