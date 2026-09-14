package com.studentfinancetracker.authenticationService.RateLimit;

import org.springframework.stereotype.Component;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Per-account login cooldown. The token buckets limit each (username, address) pair, so a caller
 * that rotates addresses gets a fresh bucket every time. This class counts failed logins per
 * account across all addresses and, once enough have piled up from enough different sources, holds
 * that account's logins back for a while.
 *
 * Flow:
 *   1. recordFailure: add one failed login for the account. Each source (an IPv4 address, or an
 *      IPv6 /64 network) adds at most perSourceCap failures per window, so one caller alone can
 *      never reach failureThreshold. When the account reaches the threshold, a cooldown starts and
 *      the count starts again from zero.
 *   2. cooldownSecondsRemaining: during a cooldown, the seconds left; 0 when the account may be
 *      tried. A source that logged in to this account successfully in the last 30 days is never
 *      held by the cooldown, so the owner can still sign in from a usual address while the account
 *      is under attack.
 *   3. recordSuccess: remember the source as one the account's owner uses (the 5 most recent).
 *   4. Failures in a window that ran out without reaching the threshold are forgotten.
 *   5. At most once a minute, accounts with nothing left to remember are removed.
 *
 * Used by: AuthRateLimitGuard.
 * Uses: RateLimitProperties.Lockout, Clock (ClockConfig).
 *
 * Notes:
 *   - Accounts are keyed by the folded username, so names that do not exist are tracked too. A
 *     cooldown looks the same for both, so it does not reveal which usernames are real.
 *   - A failure is only recorded after a full credential check, so new accounts appear no faster
 *     than BCrypt allows, and the clean-up keeps the map bounded.
 *   - The address always comes from the connection as a literal, so turning it into an InetAddress
 *     never performs a DNS lookup.
 *   - Each account is updated under its own lock. An account removed by the clean-up while another
 *     request is recording on it loses that one record, which is harmless because only idle, empty
 *     accounts are removed.
 *   - If the system clock is set back, a cooldown never lasts longer than one cooldown period from
 *     the current time.
 *   - The state lives in this process only and is lost on restart.
 */
@Component
public class LoginFailureTracker {

    private static final long SWEEP_INTERVAL_MILLIS = 60_000L;
    private static final long TRUSTED_TTL_MILLIS = Duration.ofDays(30).toMillis();
    private static final int MAX_TRUSTED_SOURCES = 5;

    private final Clock clock;
    private final ConcurrentHashMap<String, Account> accounts = new ConcurrentHashMap<>();
    private final AtomicLong lastSweepMillis;

    public LoginFailureTracker(Clock clock) {
        this.clock = clock;
        this.lastSweepMillis = new AtomicLong(clock.millis());
    }

    public long cooldownSecondsRemaining(String account, String ip) {
        long now = clock.millis();
        Account state = accounts.get(account);
        long remainingMillis = state == null ? 0L : state.cooldownRemainingMillis(sourceOf(ip), now);
        maybeEvict(now);
        return remainingMillis <= 0 ? 0L : Math.max(1L, (remainingMillis + 999L) / 1000L);
    }

    public boolean recordFailure(String account, String ip, RateLimitProperties.Lockout cfg) {
        long now = clock.millis();
        boolean started = accounts.computeIfAbsent(account, k -> new Account(cfg))
                .recordFailure(sourceOf(ip), now);
        maybeEvict(now);
        return started;
    }

    public void recordSuccess(String account, String ip, RateLimitProperties.Lockout cfg) {
        long now = clock.millis();
        accounts.computeIfAbsent(account, k -> new Account(cfg)).recordSuccess(sourceOf(ip), now);
        maybeEvict(now);
    }

    static String sourceOf(String ip) {
        if (ip == null || ip.indexOf(':') < 0) {
            return ip;
        }
        try {
            InetAddress address = InetAddress.getByName(ip);
            if (!(address instanceof Inet6Address)) {
                return address.getHostAddress();
            }
            byte[] bytes = address.getAddress();
            StringBuilder network = new StringBuilder();
            for (int i = 0; i < 8; i += 2) {
                if (i > 0) {
                    network.append(':');
                }
                network.append(Integer.toHexString(((bytes[i] & 0xff) << 8) | (bytes[i + 1] & 0xff)));
            }
            return network.append("::/64").toString();
        } catch (UnknownHostException e) {
            return ip;
        }
    }

    private void maybeEvict(long now) {
        long last = lastSweepMillis.get();
        if (now - last < SWEEP_INTERVAL_MILLIS) {
            return;
        }
        if (!lastSweepMillis.compareAndSet(last, now)) {
            return;
        }
        accounts.values().removeIf(account -> account.isIdle(now));
    }

    private static final class Account {
        private final int failureThreshold;
        private final int perSourceCap;
        private final long windowMillis;
        private final long cooldownMillis;
        private final Map<String, Integer> failuresBySource = new HashMap<>();
        private final LinkedHashMap<String, Long> trustedSources = new LinkedHashMap<>();
        private int failures;
        private long windowStartMillis;
        private long cooldownUntilMillis;

        Account(RateLimitProperties.Lockout cfg) {
            this.failureThreshold = cfg.getFailureThreshold();
            this.perSourceCap = cfg.getPerSourceCap();
            this.windowMillis = cfg.getWindow().toMillis();
            this.cooldownMillis = cfg.getCooldown().toMillis();
        }

        synchronized boolean recordFailure(String source, long now) {
            expire(now);
            if (now < cooldownUntilMillis) {
                return false;
            }
            int fromSource = failuresBySource.getOrDefault(source, 0);
            if (fromSource >= perSourceCap) {
                return false;
            }
            if (failures == 0) {
                windowStartMillis = now;
            }
            failuresBySource.put(source, fromSource + 1);
            failures++;
            if (failures < failureThreshold) {
                return false;
            }
            cooldownUntilMillis = now + cooldownMillis;
            failuresBySource.clear();
            failures = 0;
            return true;
        }

        synchronized long cooldownRemainingMillis(String source, long now) {
            expire(now);
            if (now >= cooldownUntilMillis || isTrusted(source, now)) {
                return 0L;
            }
            return cooldownUntilMillis - now;
        }

        synchronized void recordSuccess(String source, long now) {
            trustedSources.remove(source);
            trustedSources.put(source, now);
            while (trustedSources.size() > MAX_TRUSTED_SOURCES) {
                Iterator<String> eldest = trustedSources.keySet().iterator();
                eldest.next();
                eldest.remove();
            }
        }

        synchronized boolean isIdle(long now) {
            expire(now);
            return now >= cooldownUntilMillis && failures == 0 && trustedSources.isEmpty();
        }

        private boolean isTrusted(String source, long now) {
            Long since = trustedSources.get(source);
            return since != null && now - since < TRUSTED_TTL_MILLIS;
        }

        private void expire(long now) {
            if (cooldownUntilMillis - now > cooldownMillis) {
                cooldownUntilMillis = now + cooldownMillis;
            }
            if (windowStartMillis > now) {
                windowStartMillis = now;
            }
            if (failures > 0 && now - windowStartMillis >= windowMillis) {
                failuresBySource.clear();
                failures = 0;
            }
            trustedSources.values().removeIf(since -> now - since >= TRUSTED_TTL_MILLIS);
        }
    }

}