package com.studentfinancetracker.authenticationService.RateLimit;

import com.studentfinancetracker.authenticationService.Client.Event.EventClient;
import com.studentfinancetracker.authenticationService.Exception.RateLimitExceededException;
import com.studentfinancetracker.authenticationService.Utility.UsernameFolding;

import org.springframework.stereotype.Component;

/**
 * The rate-limit policy of the /auth endpoints and of account deletion. Every /auth call first
 * takes a token from a bucket shared by all /auth requests of the client address, then from the
 * bucket of the specific endpoint. An empty bucket throws RateLimitExceededException. Logins then
 * also pass through a per-account cooldown that counts failed attempts across all addresses.
 *
 * Buckets:
 *   - User login: one bucket per username and address.
 *   - Admin login: one bucket per username and address, with stricter limits.
 *   - Register: one bucket per address.
 *   - Global: one bucket per address, which catches a client that keeps changing the username.
 *   - Account delete: one bucket per user id, taken before the password is checked, so a stolen
 *     token cannot be used to guess the account's password quickly. It does not use the global
 *     per-address bucket: the caller is already signed in and identified by the token.
 *
 * Cooldowns:
 *   - User login and admin login: one per username, fed by recordUserLoginFailure and
 *     recordAdminLoginFailure. While a cooldown runs, logins for that username answer 429 before
 *     the password is checked, except from an address that recently logged in to it (see
 *     LoginFailureTracker). The start of a cooldown is recorded in the audit log as LOGIN_COOLDOWN
 *     or ADMIN_LOGIN_COOLDOWN.
 *
 * Used by: AuthController.
 * Uses: TokenBucketRateLimiter, LoginFailureTracker, RateLimitProperties, EventClient,
 *       UsernameFolding.
 *
 * Notes:
 *   - A cooldown answers with the same 429 as an empty bucket, so it does not tell a caller that an
 *     account is being targeted.
 */
@Component
public class AuthRateLimitGuard {

    private final TokenBucketRateLimiter limiter;
    private final LoginFailureTracker failureTracker;
    private final RateLimitProperties props;
    private final EventClient eventClient;

    public AuthRateLimitGuard(TokenBucketRateLimiter limiter, LoginFailureTracker failureTracker,
                              RateLimitProperties props, EventClient eventClient) {
        this.limiter = limiter;
        this.failureTracker = failureTracker;
        this.props = props;
        this.eventClient = eventClient;
    }

    public void checkUserLogin(String username, String ip) {
        enforce("global:" + ip, props.getGlobal());
        enforce("user-login:" + username + ":" + ip, props.getUserLogin());
        enforceCooldown("user-login:" + username, ip);
    }

    public void checkAdminLogin(String username, String ip) {
        enforce("global:" + ip, props.getGlobal());
        enforce("admin-login:" + username + ":" + ip, props.getAdminLogin());
        enforceCooldown("admin-login:" + username, ip);
    }

    public void checkRegister(String ip) {
        enforce("global:" + ip, props.getGlobal());
        enforce("register:" + ip, props.getRegister());
    }

    public void checkAccountDelete(Long userId) {
        enforce("account-delete:" + userId, props.getAccountDelete());
    }

    public void recordUserLoginFailure(String username, String ip) {
        if (failureTracker.recordFailure("user-login:" + username, ip, props.getUserLoginLockout())) {
            eventClient.record("LOGIN_COOLDOWN", null, UsernameFolding.auditName(username),
                    "login cooldown started (repeated failed logins from several sources)");
        }
    }

    public void recordUserLoginSuccess(String username, String ip) {
        failureTracker.recordSuccess("user-login:" + username, ip, props.getUserLoginLockout());
    }

    public void recordAdminLoginFailure(String username, String ip) {
        if (failureTracker.recordFailure("admin-login:" + username, ip, props.getAdminLoginLockout())) {
            eventClient.record("ADMIN_LOGIN_COOLDOWN", null, UsernameFolding.auditName(username),
                    "admin login cooldown started (repeated failed logins from several sources)");
        }
    }

    public void recordAdminLoginSuccess(String username, String ip) {
        failureTracker.recordSuccess("admin-login:" + username, ip, props.getAdminLoginLockout());
    }

    private void enforce(String key, RateLimitProperties.Bucket cfg) {
        TokenBucketRateLimiter.Decision decision =
                limiter.tryConsume(key, cfg.getCapacity(), cfg.refillPerSecond());
        if (!decision.allowed()) {
            throw new RateLimitExceededException(decision.retryAfterSeconds());
        }
    }

    private void enforceCooldown(String account, String ip) {
        long retryAfterSeconds = failureTracker.cooldownSecondsRemaining(account, ip);
        if (retryAfterSeconds > 0) {
            throw new RateLimitExceededException(retryAfterSeconds);
        }
    }

}
