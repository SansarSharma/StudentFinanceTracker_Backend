package com.studentfinancetracker.authenticationService.Controller;

import com.studentfinancetracker.authenticationService.DataToObject.AuthDataToObject;
import com.studentfinancetracker.authenticationService.DataToObject.Request.DeleteAccountRequest;
import com.studentfinancetracker.authenticationService.DataToObject.Request.LoginRequest;
import com.studentfinancetracker.authenticationService.DataToObject.Request.RegisterRequest;
import com.studentfinancetracker.authenticationService.DataToObject.Respond.TokenResponse;
import com.studentfinancetracker.authenticationService.Exception.RateLimitExceededException;
import com.studentfinancetracker.authenticationService.Exception.RegistrationFailedException;
import com.studentfinancetracker.authenticationService.RateLimit.AuthRateLimitGuard;
import com.studentfinancetracker.authenticationService.Exception.AccountNotActiveException;
import com.studentfinancetracker.authenticationService.Exception.IncorrectPasswordException;
import com.studentfinancetracker.authenticationService.Exception.InvalidCredentialsException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.web.client.ResourceAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import jakarta.servlet.http.HttpServletRequest;

import static com.studentfinancetracker.authenticationService.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * Tests AuthController as a plain object, without Spring: username normalization, the 72-byte
 * password limit, the rate limit checked before any password, the folded rate-limit key on both
 * logins, which login outcomes count towards an account's cooldown, and account deletion (204, the
 * token's id only, the per-user bucket before the password). The last test pins every path, since
 * the paths are written in full on each method.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - Folding changes only how attempts are counted, never which account is looked up: the
 *     credential check gets the name trimmed and lowercased, as typed.
 *   - Registration is never folded, so an accented name reaches userService's username rule and is
 *     refused there instead of silently becoming another account.
 *   - The client address is the socket address. A forwarded-for header cannot choose the bucket.
 *   - Which roles may call /account/delete is SecurityConfig's job and is tested in
 *     AccountDeleteSecurityTest.
 */
@ExtendWith(MockitoExtension.class)
@Tag("authz")
class AuthControllerTest {

    @Mock
    private AuthDataToObject authDataToObject;

    @Mock
    private AuthRateLimitGuard rateLimitGuard;

    private AuthController controller;
    private MockHttpServletRequest http;

    @BeforeEach
    void setUp() {
        controller = new AuthController(authDataToObject, rateLimitGuard);
        http = new MockHttpServletRequest();
        http.setRemoteAddr(CLIENT_IP);
    }

    @Test
    void login_normalizesTheUsername_beforeItBecomesTheRateLimitKey() {
        when(authDataToObject.login(new LoginRequest("sansarone", RAW_PASSWORD))).thenReturn(TokenResponse.bearer(ISSUED_TOKEN));

        ResponseEntity<TokenResponse> result = controller.login(new LoginRequest("  SansarOne ", RAW_PASSWORD), http);

        verify(rateLimitGuard, times(1)).checkUserLogin("sansarone", CLIENT_IP);
        assertThat(result.getStatusCode().value()).isEqualTo(200);
        assertThat(result.getBody().token()).isEqualTo(ISSUED_TOKEN);
    }

    @Test
    void login_rateLimitIsCheckedBeforeAnyPasswordIsTested() {
        doThrow(new RateLimitExceededException(1)).when(rateLimitGuard).checkUserLogin("sansarone", CLIENT_IP);

        assertThatThrownBy(() -> controller.login(new LoginRequest("sansarone", RAW_PASSWORD), http))
                .isInstanceOf(RateLimitExceededException.class);

        verifyNoInteractions(authDataToObject);
    }

    @Test
    void adminLogin_isNormalized_andUsesTheAdminBucket() {
        when(authDataToObject.adminLogin(new LoginRequest("admin_one", RAW_PASSWORD))).thenReturn(TokenResponse.bearer(ISSUED_TOKEN));

        controller.adminLogin(new LoginRequest("ADMIN_ONE", RAW_PASSWORD), http);

        verify(rateLimitGuard, times(1)).checkAdminLogin("admin_one", CLIENT_IP);
        verify(rateLimitGuard, never()).checkUserLogin(anyString(), anyString());
    }

    @ParameterizedTest
    @MethodSource("com.studentfinancetracker.authenticationService.TestData#foldedTwinsOfSansarOne")
    void login_everySpellingOfSansarOne_sharesSansarOnesBucket(String typed) {
        controller.login(new LoginRequest(typed, RAW_PASSWORD), http);

        verify(rateLimitGuard, times(1)).checkUserLogin("sansarone", CLIENT_IP);
    }

    @Test
    void login_accentVariant_isFoldedForTheBucketOnly_theLookupGetsTheNameAsTyped() {
        LoginRequest asTyped = new LoginRequest("sansaron\u00E9", RAW_PASSWORD);
        when(authDataToObject.login(asTyped)).thenReturn(TokenResponse.bearer(ISSUED_TOKEN));

        ResponseEntity<TokenResponse> result = controller.login(new LoginRequest("  Sansaron\u00C9 ", RAW_PASSWORD), http);

        verify(rateLimitGuard, times(1)).checkUserLogin("sansarone", CLIENT_IP);
        verify(authDataToObject, times(1)).login(asTyped);
        verify(authDataToObject, never()).login(new LoginRequest("sansarone", RAW_PASSWORD));
        assertThat(result.getBody().token()).isEqualTo(ISSUED_TOKEN);
    }

    @Test
    void login_wrongPassword_isCountedAgainstTheAccount_andStillAnswered401() {
        when(authDataToObject.login(new LoginRequest("sansarone", WRONG_PASSWORD))).thenThrow(new InvalidCredentialsException());

        assertThatThrownBy(() -> controller.login(new LoginRequest("SansarOne", WRONG_PASSWORD), http))
                .isInstanceOf(InvalidCredentialsException.class);

        verify(rateLimitGuard, times(1)).recordUserLoginFailure("sansarone", CLIENT_IP);
        verify(rateLimitGuard, never()).recordUserLoginSuccess(anyString(), anyString());
    }

    @Test
    void login_accentVariant_isCountedUnderTheFoldedName_soSpellingsCannotSplitTheCount() {
        when(authDataToObject.login(new LoginRequest("sansaron\u00E9", WRONG_PASSWORD))).thenThrow(new InvalidCredentialsException());

        assertThatThrownBy(() -> controller.login(new LoginRequest("Sansaron\u00C9", WRONG_PASSWORD), http))
                .isInstanceOf(InvalidCredentialsException.class);

        verify(rateLimitGuard, times(1)).recordUserLoginFailure("sansarone", CLIENT_IP);
    }

    @Test
    void login_success_marksTheAddressAsTheOwners() {
        when(authDataToObject.login(new LoginRequest("sansarone", RAW_PASSWORD))).thenReturn(TokenResponse.bearer(ISSUED_TOKEN));

        controller.login(new LoginRequest("sansarone", RAW_PASSWORD), http);

        verify(rateLimitGuard, times(1)).recordUserLoginSuccess("sansarone", CLIENT_IP);
        verify(rateLimitGuard, never()).recordUserLoginFailure(anyString(), anyString());
    }

    @Test
    void login_blockedAccount_hadTheRightPassword_soItCountsAsNeitherFailureNorSuccess() {
        when(authDataToObject.login(new LoginRequest("banned_user", RAW_PASSWORD))).thenThrow(new AccountNotActiveException("BANNED"));

        assertThatThrownBy(() -> controller.login(new LoginRequest("banned_user", RAW_PASSWORD), http))
                .isInstanceOf(AccountNotActiveException.class);

        verify(rateLimitGuard, never()).recordUserLoginFailure(anyString(), anyString());
        verify(rateLimitGuard, never()).recordUserLoginSuccess(anyString(), anyString());
    }

    @Test
    void login_credentialServiceDown_isNotCountedAsAGuess() {
        when(authDataToObject.login(new LoginRequest("sansarone", RAW_PASSWORD))).thenThrow(new ResourceAccessException("down"));

        assertThatThrownBy(() -> controller.login(new LoginRequest("sansarone", RAW_PASSWORD), http))
                .isInstanceOf(ResourceAccessException.class);

        verify(rateLimitGuard, never()).recordUserLoginFailure(anyString(), anyString());
    }

    @Test
    void login_refusedByARateLimitOrCooldown_recordsNothing() {
        doThrow(new RateLimitExceededException(900)).when(rateLimitGuard).checkUserLogin("sansarone", CLIENT_IP);

        assertThatThrownBy(() -> controller.login(new LoginRequest("sansarone", RAW_PASSWORD), http))
                .isInstanceOf(RateLimitExceededException.class);

        verify(rateLimitGuard, never()).recordUserLoginFailure(anyString(), anyString());
        verify(rateLimitGuard, never()).recordUserLoginSuccess(anyString(), anyString());
    }

    @Test
    void adminLogin_wrongPassword_isCountedAgainstTheAdminAccount_notAUserAccount() {
        when(authDataToObject.adminLogin(new LoginRequest("admin_one", WRONG_PASSWORD))).thenThrow(new InvalidCredentialsException());

        assertThatThrownBy(() -> controller.adminLogin(new LoginRequest("ADMIN_ONE", WRONG_PASSWORD), http))
                .isInstanceOf(InvalidCredentialsException.class);

        verify(rateLimitGuard, times(1)).recordAdminLoginFailure("admin_one", CLIENT_IP);
        verify(rateLimitGuard, never()).recordUserLoginFailure(anyString(), anyString());
    }

    @Test
    void adminLogin_success_marksTheAddressAsTheAdmins() {
        when(authDataToObject.adminLogin(new LoginRequest("admin_one", RAW_PASSWORD))).thenReturn(TokenResponse.bearer(ISSUED_TOKEN));

        controller.adminLogin(new LoginRequest("admin_one", RAW_PASSWORD), http);

        verify(rateLimitGuard, times(1)).recordAdminLoginSuccess("admin_one", CLIENT_IP);
    }

    @Test
    void adminLogin_accentVariant_sharesTheAdminBucket_soItCannotWidenPasswordGuessing() {
        LoginRequest asTyped = new LoginRequest("admin_on\u00E9", RAW_PASSWORD);
        when(authDataToObject.adminLogin(asTyped)).thenReturn(TokenResponse.bearer(ISSUED_TOKEN));

        controller.adminLogin(new LoginRequest("ADMIN_ON\u00C9", RAW_PASSWORD), http);

        verify(rateLimitGuard, times(1)).checkAdminLogin("admin_one", CLIENT_IP);
        verify(authDataToObject, times(1)).adminLogin(asTyped);
    }

    @Test
    void register_isNeverFolded_soAnAccentedNameStillReachesTheRegisterRule_andIsRefusedThere() {
        RegisterRequest asTyped = new RegisterRequest("sansaron\u00E9", RAW_PASSWORD);
        when(authDataToObject.register(asTyped)).thenReturn(TokenResponse.bearer(ISSUED_TOKEN));

        controller.register(new RegisterRequest("Sansaron\u00C9", RAW_PASSWORD), http);

        verify(authDataToObject, times(1)).register(asTyped);
        verify(authDataToObject, never()).register(new RegisterRequest("sansarone", RAW_PASSWORD));
    }

    @Test
    void register_success_is201_andRateLimitedPerIp() {
        when(authDataToObject.register(new RegisterRequest("sansarone", RAW_PASSWORD))).thenReturn(TokenResponse.bearer(ISSUED_TOKEN));

        ResponseEntity<TokenResponse> result = controller.register(new RegisterRequest("SansarOne", RAW_PASSWORD), http);

        assertThat(result.getStatusCode().value()).isEqualTo(201);
        verify(rateLimitGuard, times(1)).checkRegister(CLIENT_IP);
    }

    @Test
    void register_passwordOver72Bytes_isRejected_beforeAnythingElseRuns() {
        assertThatThrownBy(() -> controller.register(new RegisterRequest("sansarone", "é".repeat(37)), http))
                .isInstanceOf(RegistrationFailedException.class)
                .hasMessage("Password exceeds the 72-byte limit.");

        verifyNoInteractions(rateLimitGuard, authDataToObject);
    }

    @Test
    void clientIp_isTheSocketAddress_aForwardedForHeaderCannotChooseTheBucket() {
        http.addHeader("X-Forwarded-For", OTHER_IP);
        when(authDataToObject.login(new LoginRequest("sansarone", RAW_PASSWORD))).thenReturn(TokenResponse.bearer(ISSUED_TOKEN));

        controller.login(new LoginRequest("sansarone", RAW_PASSWORD), http);

        verify(rateLimitGuard, times(1)).checkUserLogin("sansarone", CLIENT_IP);
    }

    @Test
    void deleteAccount_answers204_withNoBody_forTheTokensUserOnly() {
        DeleteAccountRequest request = new DeleteAccountRequest(RAW_PASSWORD);

        ResponseEntity<Void> result = controller.deleteAccount(SANSAR_ONE_ID, request);

        assertThat(result.getStatusCode().value()).isEqualTo(204);
        assertThat(result.getBody()).isNull();
        verify(authDataToObject, times(1)).deleteAccount(SANSAR_ONE_ID, request);
        verifyNoMoreInteractions(authDataToObject);
    }

    @Test
    void deleteAccount_rateLimitIsCheckedFirst_keyedByTheTokensId() {
        DeleteAccountRequest request = new DeleteAccountRequest(RAW_PASSWORD);

        controller.deleteAccount(SANSAR_ONE_ID, request);

        InOrder order = inOrder(rateLimitGuard, authDataToObject);
        order.verify(rateLimitGuard).checkAccountDelete(SANSAR_ONE_ID);
        order.verify(authDataToObject).deleteAccount(SANSAR_ONE_ID, request);
    }

    @Test
    void deleteAccount_refusedByTheRateLimit_neverReachesThePasswordCheck() {
        doThrow(new RateLimitExceededException(60)).when(rateLimitGuard).checkAccountDelete(SANSAR_ONE_ID);

        assertThatThrownBy(() -> controller.deleteAccount(SANSAR_ONE_ID, new DeleteAccountRequest(RAW_PASSWORD)))
                .isInstanceOf(RateLimitExceededException.class);

        verifyNoInteractions(authDataToObject);
    }

    @Test
    void deleteAccount_passwordOver72Bytes_isIncorrect_afterTheRateLimit_andNothingElseRuns() {
        assertThatThrownBy(() -> controller.deleteAccount(SANSAR_ONE_ID, new DeleteAccountRequest(PASSWORD_OVER_72_BYTES)))
                .isInstanceOf(IncorrectPasswordException.class)
                .hasMessage("Password is incorrect");

        verify(rateLimitGuard, times(1)).checkAccountDelete(SANSAR_ONE_ID);
        verifyNoInteractions(authDataToObject);
    }

    @Test
    void deleteAccount_aWrongPassword_propagates_forTheHandlerToAnswer400() {
        DeleteAccountRequest request = new DeleteAccountRequest(WRONG_PASSWORD);
        doThrow(new IncorrectPasswordException()).when(authDataToObject).deleteAccount(SANSAR_ONE_ID, request);

        assertThatThrownBy(() -> controller.deleteAccount(SANSAR_ONE_ID, request))
                .isInstanceOf(IncorrectPasswordException.class);
    }

    @Test
    void everyPath_isWrittenInFull_andDeletionStaysOutsideTheTokenlessAuthPrefix() throws Exception {
        assertThat(AuthController.class.isAnnotationPresent(RequestMapping.class)).isFalse();
        assertThat(postPathOf("register", RegisterRequest.class, HttpServletRequest.class)).isEqualTo("/auth/register");
        assertThat(postPathOf("login", LoginRequest.class, HttpServletRequest.class)).isEqualTo("/auth/login");
        assertThat(postPathOf("adminLogin", LoginRequest.class, HttpServletRequest.class)).isEqualTo("/auth/admin/login");
        assertThat(postPathOf("deleteAccount", Long.class, DeleteAccountRequest.class)).isEqualTo("/account/delete");
    }

    private static String postPathOf(String method, Class<?>... parameterTypes) throws NoSuchMethodException {
        String[] paths = AuthController.class.getMethod(method, parameterTypes).getAnnotation(PostMapping.class).value();
        assertThat(paths).hasSize(1);
        return paths[0];
    }

}
