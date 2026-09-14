package com.studentfinancetracker.authenticationService.RateLimit;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * The sizes of the rate-limit buckets, bound from security.rate-limit.* in the configuration. Each
 * bucket has a capacity (the burst allowed at once) and a refill of some tokens per period (the
 * sustained rate). The same prefix holds the per-account login cooldowns: a failure threshold, the
 * most failures one source may add towards it, the window the failures are counted in, and how long
 * the cooldown lasts.
 *
 * Defaults:
 *   - global: 20 at once, then 1 every 2 seconds.
 *   - user login: 6 at once, then 1 per second.
 *   - admin login: 3 at once, then 1 every 5 seconds.
 *   - register: 3 at once, then 1 per minute.
 *   - account delete: 5 at once, then 1 per minute, per user.
 *   - user login cooldown: 50 failures within 15 minutes, at most 5 of them from one source, then
 *     15 minutes.
 *   - admin login cooldown: 20 failures within 15 minutes, at most 5 of them from one source, then
 *     15 minutes.
 *
 * Used by: AuthRateLimitGuard, LoginFailureTracker.
 *
 * Notes:
 *   - The values are validated at startup and an invalid one stops the application. A zero refill
 *     would otherwise make a bucket compute NaN tokens, or a Retry-After of Long.MAX_VALUE, and
 *     refuse every request for good.
 *   - A cooldown's per-source cap must be lower than its threshold, so no single source can start a
 *     cooldown on its own.
 *   - The setters of Bucket and Lockout and the no-argument constructors are called by Spring Boot
 *     when it binds the configuration, and isPerSourceCapBelowThreshold by the validator, not by
 *     application code. Removing a setter makes a configured value fail to bind. The top-level
 *     buckets and cooldowns are bound into the objects the fields already hold, so they need no
 *     setters.
 */
@Component
@Validated
@ConfigurationProperties(prefix = "security.rate-limit")
public class RateLimitProperties {

    @Valid @NotNull private Bucket global     = new Bucket(20, 1, Duration.ofSeconds(2));
    @Valid @NotNull private Bucket userLogin  = new Bucket(6,  1, Duration.ofSeconds(1));
    @Valid @NotNull private Bucket adminLogin = new Bucket(3,  1, Duration.ofSeconds(5));
    @Valid @NotNull private Bucket register   = new Bucket(3,  1, Duration.ofMinutes(1));
    @Valid @NotNull private Bucket accountDelete = new Bucket(5, 1, Duration.ofMinutes(1));
    @Valid @NotNull private Lockout userLoginLockout  = new Lockout(50, 5, Duration.ofMinutes(15), Duration.ofMinutes(15));
    @Valid @NotNull private Lockout adminLoginLockout = new Lockout(20, 5, Duration.ofMinutes(15), Duration.ofMinutes(15));

    public Bucket getGlobal() {
        return global;
    }

    public void setGlobal(Bucket global) {
        this.global = global;
    }

    public Bucket getUserLogin() {
        return userLogin;
    }

    public Bucket getAdminLogin() {
        return adminLogin;
    }

    public Bucket getRegister() {
        return register;
    }

    public void setRegister(Bucket register) {
        this.register = register;
    }

    public Bucket getAccountDelete() {
        return accountDelete;
    }

    public Lockout getUserLoginLockout() {
        return userLoginLockout;
    }

    public Lockout getAdminLoginLockout() {
        return adminLoginLockout;
    }

    public static class Bucket {
        @Min(1)
        private int capacity;
        @Min(1)
        private int refillTokens;
        @NotNull
        @DurationMin(millis = 1)
        private Duration refillPeriod;

        public Bucket() {
        }

        public Bucket(int capacity, int refillTokens, Duration refillPeriod) {
            this.capacity = capacity;
            this.refillTokens = refillTokens;
            this.refillPeriod = refillPeriod;
        }

        public double refillPerSecond() {
            return refillTokens * 1000.0 / refillPeriod.toMillis();
        }

        public int getCapacity() {
            return capacity;
        }

        public void setCapacity(int capacity) {
            this.capacity = capacity;
        }

        public void setRefillTokens(int refillTokens) {
            this.refillTokens = refillTokens;
        }

        public void setRefillPeriod(Duration refillPeriod) {
            this.refillPeriod = refillPeriod;
        }
    }

    public static class Lockout {
        @Min(2)
        private int failureThreshold;
        @Min(1)
        private int perSourceCap;
        @NotNull
        @DurationMin(seconds = 1)
        private Duration window;
        @NotNull
        @DurationMin(seconds = 1)
        private Duration cooldown;

        public Lockout() {
        }

        public Lockout(int failureThreshold, int perSourceCap, Duration window, Duration cooldown) {
            this.failureThreshold = failureThreshold;
            this.perSourceCap = perSourceCap;
            this.window = window;
            this.cooldown = cooldown;
        }

        @AssertTrue(message = "per-source-cap must be lower than failure-threshold, so one source cannot start a cooldown alone")
        public boolean isPerSourceCapBelowThreshold() {
            return perSourceCap < failureThreshold;
        }

        public int getFailureThreshold() {
            return failureThreshold;
        }

        public void setFailureThreshold(int failureThreshold) {
            this.failureThreshold = failureThreshold;
        }

        public int getPerSourceCap() {
            return perSourceCap;
        }

        public void setPerSourceCap(int perSourceCap) {
            this.perSourceCap = perSourceCap;
        }

        public Duration getWindow() {
            return window;
        }

        public void setWindow(Duration window) {
            this.window = window;
        }

        public Duration getCooldown() {
            return cooldown;
        }

        public void setCooldown(Duration cooldown) {
            this.cooldown = cooldown;
        }
    }

}
