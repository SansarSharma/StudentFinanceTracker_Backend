package com.studentfinancetracker.authenticationService.Service;

import com.studentfinancetracker.testSupportService.MutableClock;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.security.WeakKeyException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Date;

import static com.studentfinancetracker.authenticationService.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests JwtService: issuing and reading tokens, expiry to the second, forged tokens (another
 * secret, a rewritten role, no signature, garbage), and the minimum secret length.
 *
 * Uses: TestData, MutableClock.
 *
 * Notes:
 *   - Admin 1 and user 1 share the subject 1; the role claim is what keeps them apart.
 *   - JwtAuthenticationFilter catches any exception from parse, so the tests only check that an
 *     invalid token throws, not which exception.
 */
@Tag("authz")
class JwtServiceTest {

    private MutableClock clock;
    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        jwtService = new JwtService(SECRET, EXPIRY_MILLIS, clock);
    }

    @Nested
    class IssuingAndReading {

        @Test
        void userToken_carriesTheUserId_theUserRole_andTheIssueAndExpiryTimes() {
            Claims claims = jwtService.parse(jwtService.issue(SANSAR_ONE_ID, "USER")).getPayload();

            assertThat(claims.getSubject()).isEqualTo(String.valueOf(SANSAR_ONE_ID));
            assertThat(claims.get("role", String.class)).isEqualTo("USER");
            assertThat(claims.getIssuedAt()).isEqualTo(Date.from(clock.instant()));
            assertThat(claims.getExpiration()).isEqualTo(Date.from(clock.instant().plusMillis(EXPIRY_MILLIS)));
        }

        @Test
        void adminToken_forId1_saysADMIN_neverUSER() {
            Claims claims = jwtService.parse(jwtService.issue(ADMIN_ONE_ID, "ADMIN")).getPayload();

            assertThat(claims.getSubject()).isEqualTo("1");
            assertThat(claims.get("role", String.class)).isEqualTo("ADMIN");
        }

        @Test
        void tokenIsStillValid_oneSecondBeforeItExpires() {
            String token = jwtService.issue(SANSAR_ONE_ID, "USER");
            clock.advance(Duration.ofMillis(EXPIRY_MILLIS).minusSeconds(1));

            assertThatCode(() -> jwtService.parse(token)).doesNotThrowAnyException();
        }

        @Test
        void tokenIsRejected_oneSecondAfterItExpires() {
            String token = jwtService.issue(SANSAR_ONE_ID, "USER");
            clock.advance(Duration.ofMillis(EXPIRY_MILLIS).plusSeconds(1));

            assertThatThrownBy(() -> jwtService.parse(token)).isInstanceOf(ExpiredJwtException.class);
        }
    }

    @Nested
    class Forgeries {

        @Test
        void tokenSignedWithAnotherSecret_isRejected() {
            String foreign = signedToken(OTHER_SECRET, ADMIN_ONE_ID, "ADMIN", clock.instant());

            assertThatThrownBy(() -> jwtService.parse(foreign)).isInstanceOf(JwtException.class);
        }

        @Test
        void userTokenWithRoleRewrittenToAdmin_isRejected() {
            String forged = withRoleChangedTo(jwtService.issue(SANSAR_ONE_ID, "USER"), "ADMIN");

            assertThatThrownBy(() -> jwtService.parse(forged)).isInstanceOf(JwtException.class);
        }

        @Test
        void unsignedAlgNoneToken_isRejected() {
            assertThatThrownBy(() -> jwtService.parse(unsignedToken(ADMIN_ONE_ID, "ADMIN"))).isInstanceOf(JwtException.class);
        }

        @Test
        void garbage_isRejected() {
            assertThatThrownBy(() -> jwtService.parse("not.a.jwt")).isInstanceOf(JwtException.class);
        }

        @Test
        void emptyToken_isRejected() {
            assertThatThrownBy(() -> jwtService.parse("")).isInstanceOf(RuntimeException.class);
        }
    }

    @Nested
    class SecretStrength {

        @Test
        void secretShorterThan32Bytes_refusesToStart() {
            assertThatThrownBy(() -> new JwtService(SECRET_OF_31_BYTES, EXPIRY_MILLIS, clock))
                    .isInstanceOf(WeakKeyException.class);
        }

        @Test
        void secretOfExactly32Bytes_isAccepted() {
            assertThatCode(() -> new JwtService(SECRET_OF_32_BYTES, EXPIRY_MILLIS, clock)).doesNotThrowAnyException();
        }
    }

}
