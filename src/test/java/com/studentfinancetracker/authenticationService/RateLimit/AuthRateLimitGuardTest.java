package com.studentfinancetracker.authenticationService.RateLimit;

import com.studentfinancetracker.authenticationService.Client.Event.EventClient;
import com.studentfinancetracker.authenticationService.Exception.RateLimitExceededException;
import com.studentfinancetracker.testSupportService.Fixtures;
import com.studentfinancetracker.testSupportService.MutableClock;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static com.studentfinancetracker.authenticationService.TestData.CLIENT_IP;
import static com.studentfinancetracker.authenticationService.TestData.OTHER_IP;
import static com.studentfinancetracker.authenticationService.TestData.SANSAR_ONE_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.*;

/**
 * Tests AuthRateLimitGuard with the real limiter, the real LoginFailureTracker and the default
 * numbers: global 20 per address then 1 every 2 seconds, user login 6 then 1 per second, admin
 * login 3 then 1 every 5 seconds, register 3 then 1 per minute, account delete 5 per user then 1
 * per minute. On top, the per-account cooldown:
 * 50 failed user logins (20 for admins) within 15 minutes, at most 5 counted from one source, then
 * 15 minutes.
 *
 * Uses: TestData, MutableClock.
 *
 * Notes:
 *   - The global per-address bucket is what stops a caller who rotates usernames to get fresh
 *     buckets, and refused attempts still spend it.
 *   - The cooldown covers what the per-address buckets cannot see: many addresses guessing at one
 *     account. No single source can start a cooldown, so nobody can lock a known user out alone.
 *   - Attacking sources are documentation-range addresses (RFC 5737).
 *   - The account-delete bucket is keyed by user id, not address, and does not spend the global
 *     per-address allowance: the caller is already signed in, so the id is the identity to limit.
 */
@Tag("authz")
class AuthRateLimitGuardTest {

    private static final long COOLDOWN_SECONDS = Duration.ofMinutes(15).toSeconds();
    private static final String USER_COOLDOWN_MESSAGE =
            "login cooldown started (repeated failed logins from several sources)";
    private static final String ADMIN_COOLDOWN_MESSAGE =
            "admin login cooldown started (repeated failed logins from several sources)";

    private MutableClock clock;
    private EventClient eventClient;
    private AuthRateLimitGuard guard;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        eventClient = mock(EventClient.class);
        guard = new AuthRateLimitGuard(new TokenBucketRateLimiter(clock), new LoginFailureTracker(clock),
                new RateLimitProperties(), eventClient);
    }

    private static long retryAfterOf(Runnable attempt) {
        RateLimitExceededException refused = catchThrowableOfType(RateLimitExceededException.class, attempt::run);
        assertThat(refused).as("expected a 429").isNotNull();
        return refused.getRetryAfterSeconds();
    }

    private static String source(int i) {
        return "192.0.2." + i;
    }

    private void failUserLogins(String username, int sources, int perSource) {
        for (int s = 0; s < sources; s++) {
            for (int f = 0; f < perSource; f++) {
                guard.recordUserLoginFailure(username, source(s));
            }
        }
    }

    private void failAdminLogins(String username, int sources, int perSource) {
        for (int s = 0; s < sources; s++) {
            for (int f = 0; f < perSource; f++) {
                guard.recordAdminLoginFailure(username, source(s));
            }
        }
    }

    @Nested
    class PerEndpointLimits {

        @Test
        void userLogin_sixAttemptsPass_theSeventhIsRefused() {
            for (int i = 0; i < 6; i++) {
                guard.checkUserLogin("sansarone", CLIENT_IP);
            }

            assertThat(retryAfterOf(() -> guard.checkUserLogin("sansarone", CLIENT_IP))).isEqualTo(1);
        }

        @Test
        void adminLogin_isTighter_threeAttempts_thenAFiveSecondWait() {
            for (int i = 0; i < 3; i++) {
                guard.checkAdminLogin("admin_one", CLIENT_IP);
            }

            assertThat(retryAfterOf(() -> guard.checkAdminLogin("admin_one", CLIENT_IP))).isEqualTo(5);
        }

        @Test
        void register_threePerIp_thenAOneMinuteWait() {
            for (int i = 0; i < 3; i++) {
                guard.checkRegister(CLIENT_IP);
            }

            assertThat(retryAfterOf(() -> guard.checkRegister(CLIENT_IP))).isEqualTo(60);
        }

        @Test
        @Tag("authz")
        void accountDelete_fivePerUser_thenAOneMinuteWait() {
            for (int i = 0; i < 5; i++) {
                guard.checkAccountDelete(SANSAR_ONE_ID);
            }

            assertThat(retryAfterOf(() -> guard.checkAccountDelete(SANSAR_ONE_ID))).isEqualTo(60);
        }

        @Test
        @Tag("authz")
        void accountDelete_anotherUser_isNotAffected() {
            for (int i = 0; i < 5; i++) {
                guard.checkAccountDelete(SANSAR_ONE_ID);
            }

            assertThatCode(() -> guard.checkAccountDelete(Fixtures.COLLIDING_ID)).doesNotThrowAnyException();
        }

        @Test
        void accountDelete_doesNotSpendTheGlobalPerIpAllowance() {
            for (int i = 0; i < 5; i++) {
                guard.checkAccountDelete(SANSAR_ONE_ID);
            }

            for (int i = 0; i < 20; i++) {
                String username = "rotating_" + i;
                assertThatCode(() -> guard.checkUserLogin(username, CLIENT_IP)).doesNotThrowAnyException();
            }
        }

        @Test
        void userAndAdminLogin_useSeparateBuckets_forTheSameName() {
            for (int i = 0; i < 6; i++) {
                guard.checkUserLogin("admin_one", CLIENT_IP);
            }

            assertThatCode(() -> guard.checkAdminLogin("admin_one", CLIENT_IP)).doesNotThrowAnyException();
        }

        @Test
        void anotherIp_isNotAffected() {
            for (int i = 0; i < 6; i++) {
                guard.checkUserLogin("sansarone", CLIENT_IP);
            }

            assertThatCode(() -> guard.checkUserLogin("sansarone", OTHER_IP)).doesNotThrowAnyException();
        }

        @Test
        void afterWaiting_attemptsAreAllowedAgain() {
            for (int i = 0; i < 6; i++) {
                guard.checkUserLogin("sansarone", CLIENT_IP);
            }
            clock.advance(Duration.ofSeconds(1));

            assertThatCode(() -> guard.checkUserLogin("sansarone", CLIENT_IP)).doesNotThrowAnyException();
        }
    }

    @Nested
    class GlobalPerIpTier {

        @Test
        void rotatingUsernames_isCappedAt20PerIp() {
            for (int i = 0; i < 20; i++) {
                guard.checkUserLogin("rotated_" + i, CLIENT_IP);
            }

            assertThat(retryAfterOf(() -> guard.checkUserLogin("rotated_20", CLIENT_IP))).isEqualTo(2);
        }

        @Test
        void theGlobalTier_isSharedAcrossAllAuthEndpoints() {
            for (int i = 0; i < 6; i++) guard.checkUserLogin("sansarone", CLIENT_IP);
            for (int i = 0; i < 6; i++) guard.checkUserLogin("sansartwo", CLIENT_IP);
            for (int i = 0; i < 3; i++) guard.checkAdminLogin("admin_one", CLIENT_IP);
            for (int i = 0; i < 3; i++) guard.checkRegister(CLIENT_IP);
            guard.checkUserLogin("third_user", CLIENT_IP);
            guard.checkUserLogin("fourth_user", CLIENT_IP);

            assertThat(retryAfterOf(() -> guard.checkAdminLogin("admin_two", CLIENT_IP))).isPositive();
        }

        @Test
        void refusedAttempts_stillSpendTheIpsGlobalAllowance() {
            for (int i = 0; i < 20; i++) {
                try {
                    guard.checkUserLogin("sansarone", CLIENT_IP);
                } catch (RateLimitExceededException expectedAfterSix) {
                }
            }

            assertThat(retryAfterOf(() -> guard.checkUserLogin("fresh_name", CLIENT_IP))).isPositive();
        }

        @Test
        void anotherIp_hasItsOwnGlobalAllowance() {
            for (int i = 0; i < 20; i++) {
                guard.checkUserLogin("rotated_" + i, CLIENT_IP);
            }

            assertThatCode(() -> guard.checkUserLogin("rotated_0", OTHER_IP)).doesNotThrowAnyException();
        }
    }

    @Nested
    class PerAccountCooldown {

        @Test
        void aUserMistypingFromOneAddress_isNeverCooledDown() {
            for (int i = 0; i < 1_000; i++) {
                guard.recordUserLoginFailure("sansarone", CLIENT_IP);
            }

            assertThatCode(() -> guard.checkUserLogin("sansarone", CLIENT_IP)).doesNotThrowAnyException();
            verifyNoInteractions(eventClient);
        }

        @Test
        void oneAttackingAddress_cannotLockTheOwnerOut() {
            for (int i = 0; i < 1_000; i++) {
                guard.recordUserLoginFailure("sansarone", OTHER_IP);
            }

            assertThatCode(() -> guard.checkUserLogin("sansarone", CLIENT_IP)).doesNotThrowAnyException();
            verifyNoInteractions(eventClient);
        }

        @Test
        void fiftyFailuresFromTenAddresses_startAFifteenMinuteCooldown_forThatAccount() {
            failUserLogins("sansarone", 10, 5);

            assertThat(retryAfterOf(() -> guard.checkUserLogin("sansarone", CLIENT_IP))).isEqualTo(COOLDOWN_SECONDS);
        }

        @Test
        void fortyNineFailures_areNotYetEnough() {
            failUserLogins("sansarone", 9, 5);
            for (int f = 0; f < 4; f++) {
                guard.recordUserLoginFailure("sansarone", source(9));
            }

            assertThatCode(() -> guard.checkUserLogin("sansarone", CLIENT_IP)).doesNotThrowAnyException();
        }

        @Test
        void theCooldown429_looksLikeAnyOtherRateLimit_soItDoesNotRevealAnAttack() {
            failUserLogins("sansarone", 10, 5);

            RateLimitExceededException refused = catchThrowableOfType(RateLimitExceededException.class,
                    () -> guard.checkUserLogin("sansarone", CLIENT_IP));

            assertThat(refused).hasMessage("Too many requests. Try again in " + COOLDOWN_SECONDS + " second(s).");
        }

        @Test
        void theOwnersUsualAddress_isNotHeld_whileTheAccountIsUnderAttack() {
            guard.recordUserLoginSuccess("sansarone", CLIENT_IP);
            failUserLogins("sansarone", 10, 5);

            assertThatCode(() -> guard.checkUserLogin("sansarone", CLIENT_IP)).doesNotThrowAnyException();
            assertThat(retryAfterOf(() -> guard.checkUserLogin("sansarone", OTHER_IP))).isEqualTo(COOLDOWN_SECONDS);
        }

        @Test
        void theCooldownEnds_after15Minutes() {
            failUserLogins("sansarone", 10, 5);
            clock.advance(Duration.ofMinutes(15));

            assertThatCode(() -> guard.checkUserLogin("sansarone", OTHER_IP)).doesNotThrowAnyException();
        }

        @Test
        void otherAccounts_areUnaffected() {
            failUserLogins("sansarone", 10, 5);

            assertThatCode(() -> guard.checkUserLogin("sansartwo", OTHER_IP)).doesNotThrowAnyException();
        }

        @Test
        void aNameThatDoesNotExist_isCooledDownTheSameWay_soTheCooldownRevealsNothing() {
            failUserLogins("no_such_user", 10, 5);

            assertThat(retryAfterOf(() -> guard.checkUserLogin("no_such_user", OTHER_IP))).isEqualTo(COOLDOWN_SECONDS);
        }

        @Test
        void startingACooldown_isAuditedOnce_notOncePerFailure() {
            failUserLogins("sansarone", 10, 5);
            failUserLogins("sansarone", 10, 5);

            verify(eventClient, times(1)).record("LOGIN_COOLDOWN", null, "sansarone", USER_COOLDOWN_MESSAGE);
        }

        @Test
        void adminCooldown_isTighter_twentyFailuresFromFourAddresses() {
            failAdminLogins("admin_one", 4, 5);

            assertThat(retryAfterOf(() -> guard.checkAdminLogin("admin_one", CLIENT_IP))).isEqualTo(COOLDOWN_SECONDS);
            verify(eventClient, times(1)).record("ADMIN_LOGIN_COOLDOWN", null, "admin_one", ADMIN_COOLDOWN_MESSAGE);
        }

        @Test
        void userAndAdminCooldowns_areSeparate_forTheSameName() {
            failUserLogins("admin_one", 10, 5);

            assertThatCode(() -> guard.checkAdminLogin("admin_one", OTHER_IP)).doesNotThrowAnyException();
        }

        @Test
        void anAdminsUsualAddress_isNotHeld() {
            guard.recordAdminLoginSuccess("admin_one", CLIENT_IP);
            failAdminLogins("admin_one", 4, 5);

            assertThatCode(() -> guard.checkAdminLogin("admin_one", CLIENT_IP)).doesNotThrowAnyException();
        }
    }

    @Nested
    class DefaultNumbers {

        @Test
        void defaults_matchTheLockedPolicy() {
            RateLimitProperties props = new RateLimitProperties();

            assertThat(props.getGlobal().getCapacity()).isEqualTo(20);
            assertThat(props.getGlobal().refillPerSecond()).isEqualTo(0.5);
            assertThat(props.getUserLogin().getCapacity()).isEqualTo(6);
            assertThat(props.getUserLogin().refillPerSecond()).isEqualTo(1.0);
            assertThat(props.getAdminLogin().getCapacity()).isEqualTo(3);
            assertThat(props.getAdminLogin().refillPerSecond()).isEqualTo(0.2);
            assertThat(props.getRegister().getCapacity()).isEqualTo(3);
            assertThat(props.getRegister().refillPerSecond()).isEqualTo(1.0 / 60);
            assertThat(props.getAccountDelete().getCapacity()).isEqualTo(5);
            assertThat(props.getAccountDelete().refillPerSecond()).isEqualTo(1.0 / 60);
        }

        @Test
        void lockoutDefaults_matchTheLockedPolicy() {
            RateLimitProperties props = new RateLimitProperties();

            assertThat(props.getUserLoginLockout().getFailureThreshold()).isEqualTo(50);
            assertThat(props.getUserLoginLockout().getPerSourceCap()).isEqualTo(5);
            assertThat(props.getUserLoginLockout().getWindow()).isEqualTo(Duration.ofMinutes(15));
            assertThat(props.getUserLoginLockout().getCooldown()).isEqualTo(Duration.ofMinutes(15));
            assertThat(props.getAdminLoginLockout().getFailureThreshold()).isEqualTo(20);
            assertThat(props.getAdminLoginLockout().getPerSourceCap()).isEqualTo(5);
            assertThat(props.getAdminLoginLockout().getWindow()).isEqualTo(Duration.ofMinutes(15));
            assertThat(props.getAdminLoginLockout().getCooldown()).isEqualTo(Duration.ofMinutes(15));
        }
    }

}
