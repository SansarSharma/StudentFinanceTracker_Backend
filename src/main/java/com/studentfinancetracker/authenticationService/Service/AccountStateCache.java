package com.studentfinancetracker.authenticationService.Service;

import com.studentfinancetracker.authenticationService.Client.User.UserClient;
import com.studentfinancetracker.authenticationService.Client.User.UserData;

import org.springframework.stereotype.Component;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Makes a suspension or ban take effect within seconds instead of when the user's token expires. It
 * remembers for 30 seconds whether each user is active, so checking a request costs one lookup per
 * user per 30 seconds instead of one per request.
 *
 * Flow:
 *   1. isActive: an entry younger than 30 seconds answers directly.
 *   2. Otherwise userService is asked for the user. ACTIVE counts as active; any other state, or a
 *      user that no longer exists, counts as not active. The answer is stored for the next 30
 *      seconds.
 *   3. If userService cannot be reached, the last known answer is kept for another 30 seconds: an
 *      active user stays signed in during an outage, and a banned user stays blocked. Only a user
 *      about whom nothing is known yet is treated as active.
 *   4. record: the login path stores the state it has just read from userService, replacing any
 *      older entry. Account deletion records 'not active' the moment the account is marked deleted.
 *
 * Used by: JwtAuthenticationFilter (isActive, on every request with a USER token), AuthService
 *          (record, at login), AccountDeletionService (record, after the account is marked
 *          deleted).
 * Uses: UserClient, Clock (ClockConfig).
 *
 * Notes:
 *   - Entries are immutable and every write is one atomic map operation. A lookup result never
 *     replaces a newer state that a login recorded while the lookup was running.
 *   - An entry whose timestamp lies in the future (the system clock was set back) counts as
 *     expired, so a clock change cannot keep an entry alive.
 *   - There is one entry per user who has made a request. Entries are not evicted; their number is
 *     bounded by the number of real accounts.
 */
@Component
public class AccountStateCache {

    private static final Logger log = LoggerFactory.getLogger(AccountStateCache.class);

    private static final long TTL_MILLIS = 30_000L;

    private final UserClient userClient;
    private final Clock clock;
    private final ConcurrentHashMap<Long, Entry> cache = new ConcurrentHashMap<>();

    public AccountStateCache(UserClient userClient, Clock clock) {
        this.userClient = userClient;
        this.clock = clock;
    }

    public boolean isActive(Long userId) {
        long startedAt = clock.millis();
        Entry cached = cache.get(userId);
        if (cached != null && isFresh(cached, startedAt)) {
            return cached.active();
        }

        Boolean fetched = fetchActive(userId);

        if (fetched != null) {
            // Stamp the result with the time the lookup started and keep any live entry written after that
            // moment: a login that recorded a newer state while this lookup was in flight must win.
            Entry mine = new Entry(fetched, startedAt, true);
            long finishedAt = clock.millis();
            Entry kept = cache.merge(userId, mine, (current, candidate) ->
                    current.live() && current.cachedAtMillis() >= candidate.cachedAtMillis()
                            && isFresh(current, finishedAt) ? current : candidate);
            return kept.active();
        }

        if (cached != null) {
            // Lookup failed: re-arm the last-known state for one more TTL, unless another thread has already
            // replaced the entry with something newer.
            cache.replace(userId, cached, new Entry(cached.active(), startedAt, false));
            Entry latest = cache.get(userId);
            return latest != null ? latest.active() : cached.active();
        }
        Entry existing = cache.putIfAbsent(userId, new Entry(true, startedAt, false));
        return existing != null ? existing.active() : true;
    }

    public void record(Long userId, boolean active) {
        cache.put(userId, new Entry(active, clock.millis(), true));
    }

    private boolean isFresh(Entry entry, long now) {
        long age = now - entry.cachedAtMillis();
        return age >= 0 && age < TTL_MILLIS;
    }

    private Boolean fetchActive(Long userId) {
        try {
            UserData user = userClient.fetchById(userId);
            return user != null && "ACTIVE".equals(user.accountState());
        } catch (Exception e) {
            log.warn("Account-state lookup failed for userId={} - serving the last-known state (ACTIVE if none): {}",
                    userId, e.toString());
            return null;
        }
    }

    private record Entry(boolean active, long cachedAtMillis, boolean live) {}

}
