package com.studentfinancetracker.authenticationService.DataToObject.Request;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import static com.studentfinancetracker.authenticationService.TestData.RAW_PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests the validation rules of DeleteAccountRequest through the real Bean Validation engine, the
 * same check @Valid applies before AuthController.deleteAccount is called.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - The password is capped at 72 characters, the longest a stored password can be, so a longer
 *     one is a 400 here before it reaches the rate limit or userService.
 *   - The record has no user id field, so a caller cannot name another account in the body: the
 *     account deleted is always the token's.
 */
@Tag("authz")
class DeleteAccountRequestTest {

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

    private static Set<String> rejectedFields(DeleteAccountRequest request) {
        return validator.validate(request).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }

    @Test
    void ordinaryPassword_isValid() {
        assertThat(rejectedFields(new DeleteAccountRequest(RAW_PASSWORD))).isEmpty();
    }

    @Test
    void passwordOf72Characters_theLongestThatCanExist_isAccepted() {
        assertThat(rejectedFields(new DeleteAccountRequest("p".repeat(72)))).isEmpty();
    }

    @Test
    void passwordOf73Characters_isRejected() {
        assertThat(rejectedFields(new DeleteAccountRequest("p".repeat(73)))).containsExactly("password");
    }

    @Test
    void blankPassword_isRejected() {
        assertThat(rejectedFields(new DeleteAccountRequest("   "))).containsExactly("password");
    }

    @Test
    void missingPassword_isRejected() {
        assertThat(rejectedFields(new DeleteAccountRequest(null))).containsExactly("password");
    }

    @Test
    void theBody_carriesOnlyThePassword_neverAUserId() {
        assertThat(Arrays.stream(DeleteAccountRequest.class.getRecordComponents()).map(RecordComponent::getName))
                .containsExactly("password");
    }

}
