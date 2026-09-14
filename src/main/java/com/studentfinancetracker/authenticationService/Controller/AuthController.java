package com.studentfinancetracker.authenticationService.Controller;

import com.studentfinancetracker.authenticationService.DataToObject.AuthDataToObject;
import com.studentfinancetracker.authenticationService.DataToObject.Request.DeleteAccountRequest;
import com.studentfinancetracker.authenticationService.DataToObject.Request.LoginRequest;
import com.studentfinancetracker.authenticationService.DataToObject.Request.RegisterRequest;
import com.studentfinancetracker.authenticationService.DataToObject.Respond.TokenResponse;
import com.studentfinancetracker.authenticationService.Exception.IncorrectPasswordException;
import com.studentfinancetracker.authenticationService.Exception.InvalidCredentialsException;
import com.studentfinancetracker.authenticationService.Exception.RegistrationFailedException;
import com.studentfinancetracker.authenticationService.RateLimit.AuthRateLimitGuard;
import com.studentfinancetracker.authenticationService.Utility.UsernameFolding;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Public authentication API: POST /auth/register (201), POST /auth/login and POST
 * /auth/admin/login, which are the only endpoints that work without a token and each answer with a
 * JWT; and POST /account/delete (204), which needs a USER token and deletes the caller's own
 * account. Every endpoint is rate limited: a client over a limit gets 429 with a Retry-After header.
 *
 * Flow:
 *   1. The request body is validated (required fields and maximum lengths).
 *   2. The username is trimmed and lowercased once, so the same form is used for the rate-limit
 *      key, the credential check and the audit log.
 *   3. Register only: a password longer than 72 bytes is refused. The length rule on the request
 *      counts characters, while BCrypt's limit is in bytes.
 *   4. The rate limits are checked. For the two logins the key is the folded username (accents and
 *      invisible characters removed, see UsernameFolding) plus the client address, so every
 *      spelling of one name shares one bucket. Folding is used for the key only; the credential
 *      check receives the trimmed, lowercased name, which must match the stored name exactly. For
 *      the two logins the account's cooldown is checked as well.
 *   5. AuthDataToObject performs the registration or login and the token is returned.
 *   6. Logins only: a wrong username or password counts towards the account's cooldown, and a
 *      successful login marks the client address as one the account's owner uses, so a cooldown
 *      does not hold it back. A login refused because the account is suspended or banned counts
 *      as neither.
 *   7. Account deletion: the body is validated, the caller's account-delete bucket is checked
 *      (keyed by the user id from the token), a password longer than 72 bytes is refused as
 *      incorrect, and AuthDataToObject runs the deletion. The answer is 204 with no body.
 *
 * Used by: the frontend.
 * Uses: AuthDataToObject, AuthRateLimitGuard, UsernameFolding. Errors are turned into JSON by
 *       AuthExceptionHandler.
 *
 * Notes:
 *   - The client address is the address of the connection. Forwarding headers are not read, so
 *     behind a reverse proxy every client is seen under the proxy's address.
 *   - The paths are written in full on each method, with no class-level prefix, because
 *     /account/delete must stay outside /auth/**: SecurityConfig lets /auth/** through without a
 *     token, and the deletion must fall under the USER-only rule.
 *   - The deletion's rate limit is checked before the password, like the logins, so a refused
 *     attempt never reaches userService. Its bucket is per user, not per address: the caller is
 *     signed in, so the id is the identity to limit.
 *   - A wrong password on deletion is 400, not 401, so the frontend does not sign the user out.
 */
@RestController
public class AuthController {

    private static final int MAX_PASSWORD_BYTES = 72;

    private final AuthDataToObject authDataToObject;
    private final AuthRateLimitGuard rateLimitGuard;

    public AuthController(AuthDataToObject authDataToObject, AuthRateLimitGuard rateLimitGuard) {
        this.authDataToObject = authDataToObject;
        this.rateLimitGuard = rateLimitGuard;
    }

    @PostMapping("/auth/register")
    public ResponseEntity<TokenResponse> register(@Valid @RequestBody RegisterRequest request,
                                                  HttpServletRequest http) {
        RegisterRequest normalized = new RegisterRequest(normalize(request.username()), request.password());

        if (request.password() != null
                && request.password().getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new RegistrationFailedException(
                    "Password exceeds the 72-byte limit.");
        }

        rateLimitGuard.checkRegister(clientIp(http));
        return ResponseEntity.status(HttpStatus.CREATED).body(authDataToObject.register(normalized));
    }

    @PostMapping("/auth/login")
    public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request,
                                               HttpServletRequest http) {
        LoginRequest normalized = new LoginRequest(normalize(request.username()), request.password());
        String account = UsernameFolding.fold(normalized.username());
        String ip = clientIp(http);
        rateLimitGuard.checkUserLogin(account, ip);
        TokenResponse token;
        try {
            token = authDataToObject.login(normalized);
        } catch (InvalidCredentialsException e) {
            rateLimitGuard.recordUserLoginFailure(account, ip);
            throw e;
        }
        rateLimitGuard.recordUserLoginSuccess(account, ip);
        return ResponseEntity.ok(token);
    }

    @PostMapping("/auth/admin/login")
    public ResponseEntity<TokenResponse> adminLogin(@Valid @RequestBody LoginRequest request,
                                                    HttpServletRequest http) {
        LoginRequest normalized = new LoginRequest(normalize(request.username()), request.password());
        String account = UsernameFolding.fold(normalized.username());
        String ip = clientIp(http);
        rateLimitGuard.checkAdminLogin(account, ip);
        TokenResponse token;
        try {
            token = authDataToObject.adminLogin(normalized);
        } catch (InvalidCredentialsException e) {
            rateLimitGuard.recordAdminLoginFailure(account, ip);
            throw e;
        }
        rateLimitGuard.recordAdminLoginSuccess(account, ip);
        return ResponseEntity.ok(token);
    }

    @PostMapping("/account/delete")
    public ResponseEntity<Void> deleteAccount(@AuthenticationPrincipal Long userId,
                                              @Valid @RequestBody DeleteAccountRequest request) {
        rateLimitGuard.checkAccountDelete(userId);
        if (request.password() != null
                && request.password().getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new IncorrectPasswordException();
        }
        authDataToObject.deleteAccount(userId, request);
        return ResponseEntity.noContent().build();
    }

    private static String normalize(String username) {
        return username == null ? null : username.strip().toLowerCase(Locale.ROOT);
    }

    private static String clientIp(HttpServletRequest request) {
        return request.getRemoteAddr();
    }

}
