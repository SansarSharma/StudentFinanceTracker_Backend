package com.studentfinancetracker.authenticationService.RateLimit;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * An in-memory token-bucket rate limiter. Each key has a bucket that holds up to 'capacity' tokens
 * and refills at a steady rate. A request takes one token; when the bucket is empty the request is
 * refused and told how many seconds to wait.
 *
 * Flow:
 *   1. tryConsume: find the bucket of the key, creating a full one on first use.
 *   2. Add the tokens earned since the bucket was last used, up to its capacity.
 *   3. If at least one token is there, take it and allow the request.
 *   4. Otherwise refuse, with the number of seconds until one token is available (at least 1).
 *   5. At most once a minute, remove buckets that are full again and have not been used for 10
 *      minutes.
 *
 * Used by: AuthRateLimitGuard.
 * Uses: Clock (ClockConfig).
 *
 * Notes:
 *   - The clean-up matters because keys contain usernames chosen by the caller; without it the map
 *     would grow without limit.
 *   - Each bucket is updated under its own lock, and only one thread at a time runs the clean-up.
 *   - If the system clock is set back, the elapsed time counts as zero instead of going negative.
 *   - The state lives in this process only and is lost on restart.
 */
@Component
public class TokenBucketRateLimiter {

    private static final long SWEEP_INTERVAL_MILLIS = 60_000L;
    private static final long IDLE_EVICTION_MILLIS  = 10L * 60_000L;

    private final Clock clock;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final AtomicLong lastSweepMillis;

    public TokenBucketRateLimiter(Clock clock) {
        this.clock = clock;
        this.lastSweepMillis = new AtomicLong(clock.millis());
    }

    public Decision tryConsume(String key, int capacity, double refillPerSecond) {
        long now = clock.millis();
        Bucket bucket = buckets.computeIfAbsent(key, k -> new Bucket(capacity, refillPerSecond, now));
        Decision decision = bucket.tryConsume(now);
        maybeEvict(now);
        return decision;
    }

    private void maybeEvict(long now) {
        long last = lastSweepMillis.get();
        if (now - last < SWEEP_INTERVAL_MILLIS) {
            return;
        }
        if (!lastSweepMillis.compareAndSet(last, now)) {
            return;
        }
        buckets.values().removeIf(bucket -> bucket.isFullAndIdle(now, IDLE_EVICTION_MILLIS));
    }

    public record Decision(boolean allowed, long retryAfterSeconds) {}

    private static final class Bucket {
        private final int capacity;
        private final double refillPerSecond;
        private double tokens;
        private long lastRefillMillis;

        Bucket(int capacity, double refillPerSecond, long now) {
            this.capacity = capacity;
            this.refillPerSecond = refillPerSecond;
            this.tokens = capacity;
            this.lastRefillMillis = now;
        }

        synchronized Decision tryConsume(long now) {
            tokens = projected(now);
            lastRefillMillis = now;
            if (tokens >= 1.0) {
                tokens -= 1.0;
                return new Decision(true, 0L);
            }
            long retryAfter = (long) Math.ceil((1.0 - tokens) / refillPerSecond);
            return new Decision(false, Math.max(1L, retryAfter));
        }

        synchronized boolean isFullAndIdle(long now, long idleThresholdMillis) {
            return projected(now) >= capacity && (now - lastRefillMillis) >= idleThresholdMillis;
        }

        private double projected(long now) {
            double elapsedSeconds = Math.max(0L, now - lastRefillMillis) / 1000.0;
            return Math.min(capacity, tokens + elapsedSeconds * refillPerSecond);
        }
    }

}
