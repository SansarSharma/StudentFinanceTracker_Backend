package com.studentfinancetracker.authenticationService.RateLimit;

import com.studentfinancetracker.testSupportService.MutableClock;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.Map;

import static com.studentfinancetracker.authenticationService.TestData.CLIENT_IP;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests TokenBucketRateLimiter with a clock moved by hand instead of sleeps: the burst and the
 * Retry-After, refilling, a clock moving backwards, and the eviction of idle buckets.
 *
 * Uses: TestData, MutableClock.
 *
 * Notes:
 *   - spend makes a number of requests on one key and returns the last decision.
 *   - Bucket keys contain usernames chosen by the caller, so idle buckets must be released. The
 *     sweep runs at most once a minute and removes buckets idle for over ten minutes.
 */
class TokenBucketRateLimiterTest {

    private static final String KEY = "user-login:sansarone:" + CLIENT_IP;

    private MutableClock clock;
    private TokenBucketRateLimiter limiter;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        limiter = new TokenBucketRateLimiter(clock);
    }

    private TokenBucketRateLimiter.Decision spend(String key, int count, int capacity, double perSecond) {
        TokenBucketRateLimiter.Decision last = null;
        for (int i = 0; i < count; i++) {
            last = limiter.tryConsume(key, capacity, perSecond);
        }
        return last;
    }

    @SuppressWarnings("unchecked")
    private int bucketsHeld() {
        return ((Map<String, ?>) ReflectionTestUtils.getField(limiter, "buckets")).size();
    }

    @Nested
    class BurstAndRetry {

        @Test
        void aFullBucket_allowsItsCapacity_thenRefuses() {
            assertThat(spend(KEY, 6, 6, 1.0).allowed()).isTrue();

            TokenBucketRateLimiter.Decision seventh = limiter.tryConsume(KEY, 6, 1.0);

            assertThat(seventh.allowed()).isFalse();
            assertThat(seventh.retryAfterSeconds()).isEqualTo(1);
        }

        @Test
        void retryAfter_reflectsTheRefillRate() {
            spend("admin", 3, 3, 0.2);
            spend("register", 3, 3, 1.0 / 60);

            assertThat(limiter.tryConsume("admin", 3, 0.2).retryAfterSeconds()).isEqualTo(5);
            assertThat(limiter.tryConsume("register", 3, 1.0 / 60).retryAfterSeconds()).isEqualTo(60);
        }

        @Test
        void allowedRequests_reportZeroRetry() {
            assertThat(limiter.tryConsume(KEY, 6, 1.0).retryAfterSeconds()).isZero();
        }

        @Test
        void retryAfter_isNeverZeroWhenRefused_evenWithAFastRefill() {
            spend(KEY, 1, 1, 1_000.0);

            TokenBucketRateLimiter.Decision refused = limiter.tryConsume(KEY, 1, 1_000.0);

            assertThat(refused.allowed()).isFalse();
            assertThat(refused.retryAfterSeconds()).isEqualTo(1);
        }

        @Test
        void differentKeys_haveIndependentBuckets() {
            spend(KEY, 6, 6, 1.0);

            assertThat(limiter.tryConsume("user-login:sansartwo:" + CLIENT_IP, 6, 1.0).allowed()).isTrue();
        }
    }

    @Nested
    class Refill {

        @Test
        void afterOneSecond_oneMoreRequestIsAllowed_thenRefusedAgain() {
            spend(KEY, 6, 6, 1.0);
            clock.advance(Duration.ofSeconds(1));

            assertThat(limiter.tryConsume(KEY, 6, 1.0).allowed()).isTrue();
            assertThat(limiter.tryConsume(KEY, 6, 1.0).allowed()).isFalse();
        }

        @Test
        void halfARefill_isNotEnough() {
            spend(KEY, 6, 6, 1.0);
            clock.advance(Duration.ofMillis(500));

            TokenBucketRateLimiter.Decision decision = limiter.tryConsume(KEY, 6, 1.0);

            assertThat(decision.allowed()).isFalse();
            assertThat(decision.retryAfterSeconds()).isEqualTo(1);
        }

        @Test
        void aLongWait_neverRefillsPastCapacity() {
            spend(KEY, 6, 6, 1.0);
            clock.advance(Duration.ofHours(1));

            assertThat(spend(KEY, 6, 6, 1.0).allowed()).isTrue();
            assertThat(limiter.tryConsume(KEY, 6, 1.0).allowed()).isFalse();
        }

        @Test
        void clockMovingBackwards_neverMintsTokens() {
            spend(KEY, 6, 6, 1.0);
            clock.advance(Duration.ofMinutes(-5));

            assertThat(limiter.tryConsume(KEY, 6, 1.0).allowed()).isFalse();
        }
    }

    @Nested
    class Eviction {

        @Test
        void bucketsIdleOverTenMinutes_areReleased() {
            for (int i = 0; i < 100; i++) {
                limiter.tryConsume("user-login:rotated" + i + ":" + CLIENT_IP, 6, 1.0);
            }
            assertThat(bucketsHeld()).isEqualTo(100);

            clock.advance(Duration.ofMinutes(11));
            limiter.tryConsume(KEY, 6, 1.0);

            assertThat(bucketsHeld()).isEqualTo(1);
        }

        @Test
        void recentlyUsedBuckets_areKept() {
            limiter.tryConsume("old", 6, 1.0);
            clock.advance(Duration.ofMinutes(9));
            limiter.tryConsume("recent", 6, 1.0);
            clock.advance(Duration.ofMinutes(2));

            limiter.tryConsume(KEY, 6, 1.0);

            assertThat(bucketsHeld()).isEqualTo(2);
        }

        @Test
        void sweeping_happensAtMostOncePerMinute() {
            limiter.tryConsume("a", 6, 1.0);
            clock.advance(Duration.ofSeconds(30));
            limiter.tryConsume("b", 6, 1.0);

            assertThat(bucketsHeld()).isEqualTo(2);
        }

        @Test
        void anEvictedBucket_comesBackFull_soEvictionChangesNothingForTheUser() {
            spend(KEY, 6, 6, 1.0);
            clock.advance(Duration.ofMinutes(11));

            assertThat(spend(KEY, 6, 6, 1.0).allowed()).isTrue();
        }
    }

}
