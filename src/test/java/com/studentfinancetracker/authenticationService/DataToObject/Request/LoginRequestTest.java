package com.studentfinancetracker.authenticationService.DataToObject.Request;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static com.studentfinancetracker.authenticationService.TestData.RAW_PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests the validation rules of LoginRequest through the real Bean Validation engine, the same
 * check @Valid applies before AuthController is called.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - The username becomes part of a rate-limit key held in memory for minutes, so it is capped at
 *     the column width of 50, counted as sent, before trimming.
 *   - The password is capped at 72 characters, the longest a stored password can be, so a longer
 *     one is a 400 here instead of a 503 one call later.
 *   - The registration username rule is deliberately not applied: old accounts keep working, and
 *     the answer does not reveal whether a name is well formed.
 */
@Tag("authz")
class LoginRequestTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void startValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void stopValidator() {
        factory.close();
    }

    private static Set<String> rejectedFields(LoginRequest request) {
        return validator.validate(request).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }

    @Test
    void ordinaryLogin_isValid() {
        assertThat(rejectedFields(new LoginRequest("sansarone", RAW_PASSWORD))).isEmpty();
    }

    @Test
    void usernameOf50Characters_theColumnWidth_isAccepted_soNoRealAccountIsLockedOut() {
        assertThat(rejectedFields(new LoginRequest("u".repeat(50), RAW_PASSWORD))).isEmpty();
    }

    @Test
    void usernameOf51Characters_isRejected() {
        assertThat(rejectedFields(new LoginRequest("u".repeat(51), RAW_PASSWORD))).containsExactly("username");
    }

    @Test
    void aHugeUsername_isRejected_beforeItCanBecomeARateLimitKey() {
        assertThat(rejectedFields(new LoginRequest("u".repeat(1_000_000), RAW_PASSWORD))).containsExactly("username");
    }

    @Test
    void theLimitCountsTheValueAsSent_beforeAnyTrimming() {
        String paddedPast50 = " ".repeat(10) + "u".repeat(41);

        assertThat(rejectedFields(new LoginRequest(paddedPast50, RAW_PASSWORD))).containsExactly("username");
    }

    @Test
    void aGrandfatheredUsername_thatRegisterWouldRefuseToday_canStillLogIn() {
        assertThat(rejectedFields(new LoginRequest("José.Old-Name", RAW_PASSWORD))).isEmpty();
    }

    @Test
    void passwordOf72Characters_theLongestThatCanExist_isAccepted() {
        assertThat(rejectedFields(new LoginRequest("sansarone", "p".repeat(72)))).isEmpty();
    }

    @Test
    void passwordOf73Characters_isRejectedHere_asA400_insteadOfOneHopLaterAsA503() {
        assertThat(rejectedFields(new LoginRequest("sansarone", "p".repeat(73)))).containsExactly("password");
    }

    @Test
    void blankUsername_isRejected() {
        assertThat(rejectedFields(new LoginRequest("   ", RAW_PASSWORD))).containsExactly("username");
    }

    @Test
    void blankPassword_isRejected() {
        assertThat(rejectedFields(new LoginRequest("sansarone", ""))).containsExactly("password");
    }

}
