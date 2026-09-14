package com.studentfinancetracker.authenticationService.Exception;

/**
 * A rate limit or a login cooldown was hit, on an /auth endpoint or on account deletion. It
 * carries the number of seconds until a retry can succeed. Both answer the same 429, so a caller
 * cannot tell a cooldown from an empty bucket.
 *
 * Used by: AuthRateLimitGuard (thrown), AuthExceptionHandler (mapped to 429 with Retry-After).
 */
public class RateLimitExceededException extends RuntimeException {

    private final long retryAfterSeconds;

    public RateLimitExceededException(long retryAfterSeconds) {
        super("Too many requests. Try again in " + retryAfterSeconds + " second(s).");
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }

}
