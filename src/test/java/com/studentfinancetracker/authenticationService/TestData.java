package com.studentfinancetracker.authenticationService;

import com.studentfinancetracker.authenticationService.Client.Admin.AdminData;
import com.studentfinancetracker.authenticationService.Client.User.UserData;
import com.studentfinancetracker.testSupportService.Fixtures;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import org.junit.jupiter.params.provider.Arguments;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.stream.Stream;

import static org.junit.jupiter.params.provider.Arguments.argumentSet;

/**
 * Test data for authenticationService: users and an admin, secrets, ports, client addresses, token
 * builders, and the sources of the parameterized tests.
 *
 * Flow:
 *   1. createAuthData: build every user and admin fresh. Call it once per test, in @BeforeEach.
 *   2. getAuthData: return the data built by the last createAuthData call.
 *   3. signedToken, unsignedToken and withRoleChangedTo build tokens the real JwtService would
 *      never issue: a token signed with any secret, an unsigned ("alg: none") token, and a real
 *      token whose role claim was rewritten while its signature was kept.
 *   4. The static Stream methods feed the parameterized tests: nonActiveUsers,
 *      foldedTwinsOfSansarOne (spellings of "sansarone" that must share its rate-limit bucket),
 *      badServiceTokenConfigs (a configured value and part of the startup error) and
 *      wrongServiceTokens (header values that must not grant ROLE_SERVICE).
 *
 * Used by: every authenticationService test.
 * Uses: Fixtures.
 *
 * Notes:
 *   - admin_one and user_one both have id 1, so a test can show that an admin token is never read
 *     as a user token, or the other way round.
 *   - CLIENT_IP and OTHER_IP are documentation-range addresses (RFC 5737), never real hosts.
 *   - Tokens built here are valid for EXPIRY_MILLIS (one hour) from their issue time.
 *   - deletedSansarOne is sansarOne as userService answers after the account is deleted: same id,
 *     state DELETED and the tombstone name 'deleted-5'.
 *   - PASSWORD_OVER_72_BYTES is 37 characters but 74 bytes in UTF-8: it passes the 72-character
 *     limit of a request and can never be a stored password.
 */
public final class TestData {

    public static final String SECRET = "sft-test-jwt-secret-comfortably-over-32-bytes";
    public static final String OTHER_SECRET = "a-completely-different-secret-also-over-32b!";
    public static final String SECRET_OF_31_BYTES = "x".repeat(31);
    public static final String SECRET_OF_32_BYTES = "x".repeat(32);
    public static final long EXPIRY_MILLIS = 3_600_000L;

    public static final String SERVICE_TOKEN = "sft-test-service-token-at-least-32-bytes";
    public static final int PUBLIC_PORT = 8080;
    public static final int INTERNAL_PORT = 8081;

    public static final String CLIENT_IP = "203.0.113.7";
    public static final String OTHER_IP = "198.51.100.9";

    public static final String RAW_PASSWORD = "correct-horse-battery";
    public static final String WRONG_PASSWORD = "wrong-horse-battery";
    public static final String PASSWORD_OVER_72_BYTES = "\u00E9".repeat(37);
    public static final String ISSUED_TOKEN = "issued.jwt.token";

    public static final Long SANSAR_ONE_ID = Fixtures.OWNER_USER_ID;
    public static final Long ADMIN_ONE_ID = Fixtures.COLLIDING_ID;

    private static AuthData authData;

    private TestData() {
    }

    public static AuthData createAuthData() {
        authData = buildAuthData();
        return authData;
    }

    public static AuthData getAuthData() {
        if (authData == null) {
            throw new IllegalStateException("Call TestData.createAuthData() first (in @BeforeEach).");
        }
        return authData;
    }

    public record AuthData(
            UserData sansarOne,
            UserData suspendedUser,
            UserData bannedUser,
            UserData userOne,
            AdminData adminOne,
            UserData deletedSansarOne
    ) {
    }

    private static AuthData buildAuthData() {
        return new AuthData(
                new UserData(SANSAR_ONE_ID, "sansarone", "ACTIVE"),
                new UserData(13L, "suspended_user", "SUSPENDED"),
                new UserData(14L, "banned_user", "BANNED"),
                new UserData(Fixtures.COLLIDING_ID, "user_one", "ACTIVE"),
                new AdminData(ADMIN_ONE_ID, "admin_one"),
                new UserData(SANSAR_ONE_ID, "deleted-" + SANSAR_ONE_ID, "DELETED"));
    }

    public static String signedToken(String secret, Long subject, String role, Instant issuedAt) {
        return Jwts.builder()
                .subject(String.valueOf(subject))
                .claim("role", role)
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(issuedAt.plusMillis(EXPIRY_MILLIS)))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    public static String unsignedToken(Long subject, String role) {
        return Jwts.builder().subject(String.valueOf(subject)).claim("role", role).compact();
    }

    public static String withRoleChangedTo(String token, String newRole) {
        String[] parts = token.split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        String forged = payload.replaceFirst("\"role\":\"[A-Z]+\"", "\"role\":\"" + newRole + "\"");
        String forgedPart = Base64.getUrlEncoder().withoutPadding().encodeToString(forged.getBytes(StandardCharsets.UTF_8));
        return parts[0] + "." + forgedPart + "." + parts[2];
    }

    public static Stream<Arguments> nonActiveUsers() {
        AuthData data = buildAuthData();
        return Stream.of(
                argumentSet("suspendedUser", data.suspendedUser()),
                argumentSet("bannedUser", data.bannedUser()));
    }

    public static Stream<Arguments> foldedTwinsOfSansarOne() {
        return Stream.of(
                argumentSet("already canonical", "sansarone"),
                argumentSet("upper case", "SANSARONE"),
                argumentSet("padded with spaces", "  sansarone  "),
                argumentSet("accented letter", "sansaron\u00E9"),
                argumentSet("accent typed as a separate combining mark", "sansarone\u0301"),
                argumentSet("upper case with an accent", "SANSARON\u00C9"),
                argumentSet("invisible soft hyphen inside", "sansar\u00ADone"),
                argumentSet("zero-width space inside", "sansar\u200Bone"),
                argumentSet("right-to-left override in front", "\u202Esansarone"),
                argumentSet("fullwidth first letter", "\uFF53ansarone"),
                argumentSet("padded with a non-breaking space", "\u00A0sansarone"));
    }

    public static Stream<Arguments> badServiceTokenConfigs() {
        return Stream.of(
                argumentSet("missing (null)", null, "must be set"),
                argumentSet("empty", "", "must be set"),
                argumentSet("only spaces", "   ", "must be set"),
                argumentSet("31 bytes", "s".repeat(31), "at least 32 bytes (was 31)"),
                argumentSet("31 bytes of multibyte text", "é".repeat(15) + "s", "at least 32 bytes (was 31)"));
    }

    public static Stream<Arguments> wrongServiceTokens() {
        return Stream.of(
                argumentSet("a different token", "an-entirely-different-token-of-good-length"),
                argumentSet("last character changed", SERVICE_TOKEN.substring(0, SERVICE_TOKEN.length() - 1) + "X"),
                argumentSet("only the first half", SERVICE_TOKEN.substring(0, SERVICE_TOKEN.length() / 2)),
                argumentSet("real token plus extra", SERVICE_TOKEN + "x"),
                argumentSet("different case", SERVICE_TOKEN.toUpperCase()),
                argumentSet("empty header", ""));
    }

}
