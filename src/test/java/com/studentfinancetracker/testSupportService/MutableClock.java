package com.studentfinancetracker.testSupportService;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * A Clock that tests move forward by hand, so time-to-live checks, token expiry and rate-limit
 * refill are deterministic. It starts at DEFAULT_START (2026-01-15T12:00:00Z, UTC) unless given
 * another start and zone, and advance moves it forward.
 *
 * Used by: authenticationService's time-dependent tests (rate limiting, the account-state cache,
 *          JWTs, the ban window and the JWT filter).
 *
 * Notes:
 *   - withZone returns an independent copy in the new zone: advancing one does not move the other.
 */
public final class MutableClock extends Clock {

    public static final Instant DEFAULT_START = Instant.parse("2026-01-15T12:00:00Z");

    private Instant now;
    private final ZoneId zone;

    public MutableClock() {
        this(DEFAULT_START, ZoneOffset.UTC);
    }

    public MutableClock(Instant start, ZoneId zone) {
        this.now = start;
        this.zone = zone;
    }

    public void advance(Duration duration) {
        now = now.plus(duration);
    }

    @Override
    public Instant instant() {
        return now;
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId newZone) {
        return new MutableClock(now, newZone);
    }

}
