package com.studentfinancetracker.authenticationService.Service;

import com.studentfinancetracker.authenticationService.Client.Admin.AdminClient;
import com.studentfinancetracker.authenticationService.Client.Event.EventClient;
import com.studentfinancetracker.authenticationService.Client.User.UserClient;
import com.studentfinancetracker.authenticationService.Client.User.UserData;
import com.studentfinancetracker.authenticationService.Exception.AccountNotActiveException;
import com.studentfinancetracker.authenticationService.Exception.InvalidCredentialsException;
import com.studentfinancetracker.authenticationService.Exception.RegistrationFailedException;
import com.studentfinancetracker.authenticationService.TestData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.web.client.ResourceAccessException;

import java.util.Locale;

import static com.studentfinancetracker.authenticationService.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/**
 * Tests AuthService with all of its collaborators mocked: registration, user login, admin login,
 * what a login records in the AccountStateCache, and the name a failed login is audited under.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - A login records the state it has just read from userService, and only that state. Wrong
 *     passwords, outages, registrations and admin logins record nothing.
 *   - A failed login is audited under the folded username, so accent and invisible-character
 *     variants of one account appear under one name, cut to the 50-character audit column. The
 *     credential lookup still gets the name as typed.
 *   - Registrations are not audited.
 *   - Admin 1 must never get a user token or mark user 1 as active.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserClient userClient;

    @Mock
    private AdminClient adminClient;

    @Mock
    private EventClient eventClient;

    @Mock
    private JwtService jwtService;

    @Mock
    private AccountStateCache accountStateCache;

    private AuthService authService;
    private TestData.AuthData data;

    @BeforeEach
    void setUp() {
        TestData.createAuthData();
        data = TestData.getAuthData();
        authService = new AuthService(userClient, adminClient, eventClient, jwtService, accountStateCache);
    }

    private void verifyNoTokenIssued() {
        verify(jwtService, never()).issue(anyLong(), anyString());
    }

    @Nested
    class Register {

        @Test
        void newUser_getsAUserToken_immediately() {
            UserData sansarOne = data.sansarOne();
            when(userClient.register(sansarOne.username(), RAW_PASSWORD)).thenReturn(sansarOne);
            when(jwtService.issue(sansarOne.userId(), "USER")).thenReturn(ISSUED_TOKEN);

            assertThat(authService.register(sansarOne.username(), RAW_PASSWORD)).isEqualTo(ISSUED_TOKEN);
            verifyNoInteractions(adminClient, eventClient);
        }

        @Test
        void rejectedRegistration_propagates_andNoTokenIsIssued() {
            when(userClient.register(data.sansarOne().username(), RAW_PASSWORD))
                    .thenThrow(new RegistrationFailedException("Username already taken: sansarone"));

            assertThatThrownBy(() -> authService.register(data.sansarOne().username(), RAW_PASSWORD))
                    .isInstanceOf(RegistrationFailedException.class);

            verifyNoTokenIssued();
        }
    }

    @Nested
    @Tag("authz")
    class UserLogin {

        @Test
        void activeUser_withCorrectPassword_getsAUserToken_andNothingIsAudited() {
            UserData sansarOne = data.sansarOne();
            when(userClient.verify(sansarOne.username(), RAW_PASSWORD)).thenReturn(sansarOne);
            when(jwtService.issue(sansarOne.userId(), "USER")).thenReturn(ISSUED_TOKEN);

            assertThat(authService.login(sansarOne.username(), RAW_PASSWORD)).isEqualTo(ISSUED_TOKEN);
            verifyNoInteractions(eventClient, adminClient);
        }

        @Test
        void wrongPassword_isAuditedAsLoginFailed_thenRejected_withNoToken() {
            String username = data.sansarOne().username();
            when(userClient.verify(username, WRONG_PASSWORD)).thenThrow(new InvalidCredentialsException());

            assertThatThrownBy(() -> authService.login(username, WRONG_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);

            verify(eventClient, times(1)).record("LOGIN_FAILED", null, username, "login failed (bad credentials)");
            verifyNoTokenIssued();
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.authenticationService.TestData#nonActiveUsers")
        void blockedUser_withCorrectPassword_isAuditedAsBlocked_andGets403_withNoToken(UserData blocked) {
            when(userClient.verify(blocked.username(), RAW_PASSWORD)).thenReturn(blocked);
            String state = blocked.accountState().toLowerCase(Locale.ROOT);

            assertThatThrownBy(() -> authService.login(blocked.username(), RAW_PASSWORD))
                    .isInstanceOf(AccountNotActiveException.class)
                    .hasMessage("Your account has been " + state + ".");

            verify(eventClient, times(1)).record("LOGIN_BLOCKED", blocked.userId(), blocked.username(),
                    "login blocked (account " + state + ")");
            verifyNoTokenIssued();
        }

        @Test
        void bannedUser_withWrongPassword_seesOnlyTheGeneric401_theBanIsNotRevealed() {
            UserData banned = data.bannedUser();
            when(userClient.verify(banned.username(), WRONG_PASSWORD)).thenThrow(new InvalidCredentialsException());

            assertThatThrownBy(() -> authService.login(banned.username(), WRONG_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);

            verify(eventClient, never()).record(eq("LOGIN_BLOCKED"), any(), any(), any());
        }

        @Test
        void unknownAccountState_isBlocked_failsClosed() {
            UserData odd = new UserData(data.sansarOne().userId(), data.sansarOne().username(), "PENDING");
            when(userClient.verify(odd.username(), RAW_PASSWORD)).thenReturn(odd);

            assertThatThrownBy(() -> authService.login(odd.username(), RAW_PASSWORD))
                    .isInstanceOf(AccountNotActiveException.class);

            verifyNoTokenIssued();
        }

        @Test
        void userServiceDown_propagates_isNotAuditedAsAFailedLogin_andNoToken() {
            String username = data.sansarOne().username();
            when(userClient.verify(username, RAW_PASSWORD)).thenThrow(new ResourceAccessException("down"));

            assertThatThrownBy(() -> authService.login(username, RAW_PASSWORD)).isInstanceOf(ResourceAccessException.class);

            verifyNoInteractions(eventClient);
            verifyNoTokenIssued();
        }
    }

    @Nested
    @Tag("authz")
    class LoginPrimesTheBanCache {

        @Test
        void successfulLogin_recordsActive_beforeTheTokenIsIssued_soARestoredUserIsNotLockedOut() {
            UserData sansarOne = data.sansarOne();
            when(userClient.verify(sansarOne.username(), RAW_PASSWORD)).thenReturn(sansarOne);
            when(jwtService.issue(sansarOne.userId(), "USER")).thenReturn(ISSUED_TOKEN);

            authService.login(sansarOne.username(), RAW_PASSWORD);

            InOrder order = inOrder(accountStateCache, jwtService);
            order.verify(accountStateCache).record(sansarOne.userId(), true);
            order.verify(jwtService).issue(sansarOne.userId(), "USER");
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.authenticationService.TestData#nonActiveUsers")
        void blockedLogin_recordsNotActive_soTheUsersOtherSessionsAreCutOffAtOnce(UserData blocked) {
            when(userClient.verify(blocked.username(), RAW_PASSWORD)).thenReturn(blocked);

            assertThatThrownBy(() -> authService.login(blocked.username(), RAW_PASSWORD))
                    .isInstanceOf(AccountNotActiveException.class);

            verify(accountStateCache, times(1)).record(blocked.userId(), false);
            verify(accountStateCache, never()).record(blocked.userId(), true);
        }

        @Test
        void unknownAccountState_isRecordedAsNotActive_failsClosed() {
            UserData odd = new UserData(data.sansarOne().userId(), data.sansarOne().username(), "PENDING");
            when(userClient.verify(odd.username(), RAW_PASSWORD)).thenReturn(odd);

            assertThatThrownBy(() -> authService.login(odd.username(), RAW_PASSWORD))
                    .isInstanceOf(AccountNotActiveException.class);

            verify(accountStateCache, times(1)).record(odd.userId(), false);
        }

        @Test
        void wrongPassword_recordsNothing_aGuessCannotChangeAnyonesCachedState() {
            UserData banned = data.bannedUser();
            when(userClient.verify(banned.username(), WRONG_PASSWORD)).thenThrow(new InvalidCredentialsException());

            assertThatThrownBy(() -> authService.login(banned.username(), WRONG_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);

            verifyNoInteractions(accountStateCache);
        }

        @Test
        void userServiceDown_recordsNothing() {
            String username = data.sansarOne().username();
            when(userClient.verify(username, RAW_PASSWORD)).thenThrow(new ResourceAccessException("down"));

            assertThatThrownBy(() -> authService.login(username, RAW_PASSWORD)).isInstanceOf(ResourceAccessException.class);

            verifyNoInteractions(accountStateCache);
        }

        @Test
        void register_recordsNothing_theFirstRequestLooksTheStateUp() {
            UserData sansarOne = data.sansarOne();
            when(userClient.register(sansarOne.username(), RAW_PASSWORD)).thenReturn(sansarOne);
            when(jwtService.issue(sansarOne.userId(), "USER")).thenReturn(ISSUED_TOKEN);

            authService.register(sansarOne.username(), RAW_PASSWORD);

            verifyNoInteractions(accountStateCache);
        }

        @Test
        void adminLogin_recordsNothing_adminsHaveNoAccountState() {
            when(adminClient.verify(data.adminOne().username(), RAW_PASSWORD)).thenReturn(data.adminOne());
            when(jwtService.issue(ADMIN_ONE_ID, "ADMIN")).thenReturn(ISSUED_TOKEN);

            authService.adminLogin(data.adminOne().username(), RAW_PASSWORD);

            verifyNoInteractions(accountStateCache);
        }
    }

    @Nested
    class FailedLoginAuditName {

        @Test
        void userLogin_accentVariant_isAuditedUnderThePlainName_butVerifiedAsTyped() {
            String typed = "sansaroné";
            when(userClient.verify(typed, WRONG_PASSWORD)).thenThrow(new InvalidCredentialsException());

            assertThatThrownBy(() -> authService.login(typed, WRONG_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);

            verify(userClient, times(1)).verify(typed, WRONG_PASSWORD);
            verify(eventClient, times(1)).record("LOGIN_FAILED", null, "sansarone", "login failed (bad credentials)");
        }

        @Test
        void adminLogin_accentVariant_isAuditedUnderThePlainName_butVerifiedAsTyped() {
            String typed = "admin_oné";
            when(adminClient.verify(typed, WRONG_PASSWORD)).thenThrow(new InvalidCredentialsException());

            assertThatThrownBy(() -> authService.adminLogin(typed, WRONG_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);

            verify(adminClient, times(1)).verify(typed, WRONG_PASSWORD);
            verify(eventClient, times(1)).record("ADMIN_LOGIN_FAILED", null, "admin_one",
                    "admin login failed (bad credentials)");
        }

        @Test
        void nameThatGrowsWhenFolded_isCutTo50_soTheEventLogDoesNotRejectIt() {
            String typed = "ﬃ".repeat(20);
            when(userClient.verify(typed, WRONG_PASSWORD)).thenThrow(new InvalidCredentialsException());

            assertThatThrownBy(() -> authService.login(typed, WRONG_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);

            ArgumentCaptor<String> auditedName = ArgumentCaptor.forClass(String.class);
            verify(eventClient, times(1)).record(eq("LOGIN_FAILED"), isNull(), auditedName.capture(),
                    eq("login failed (bad credentials)"));
            assertThat(auditedName.getValue()).hasSize(50).startsWith("ffiffi");
        }

        @Test
        void blockedLogin_isStillAuditedUnderTheStoredUsername_notTheTypedOne() {
            UserData banned = data.bannedUser();
            String typed = "banned_usér";
            when(userClient.verify(typed, RAW_PASSWORD)).thenReturn(banned);

            assertThatThrownBy(() -> authService.login(typed, RAW_PASSWORD))
                    .isInstanceOf(AccountNotActiveException.class);

            verify(eventClient, times(1)).record("LOGIN_BLOCKED", banned.userId(), banned.username(),
                    "login blocked (account banned)");
        }
    }

    @Nested
    @Tag("authz")
    class AdminLogin {

        @Test
        void adminOne_getsAnAdminToken_neverAUserToken() {
            when(adminClient.verify(data.adminOne().username(), RAW_PASSWORD)).thenReturn(data.adminOne());
            when(jwtService.issue(ADMIN_ONE_ID, "ADMIN")).thenReturn(ISSUED_TOKEN);

            assertThat(authService.adminLogin(data.adminOne().username(), RAW_PASSWORD)).isEqualTo(ISSUED_TOKEN);

            verify(jwtService, never()).issue(anyLong(), eq("USER"));
            verifyNoInteractions(userClient, eventClient);
        }

        @Test
        void wrongPassword_isAuditedAsAdminLoginFailed_thenRejected_withNoToken() {
            String username = data.adminOne().username();
            when(adminClient.verify(username, WRONG_PASSWORD)).thenThrow(new InvalidCredentialsException());

            assertThatThrownBy(() -> authService.adminLogin(username, WRONG_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);

            verify(eventClient, times(1)).record("ADMIN_LOGIN_FAILED", null, username, "admin login failed (bad credentials)");
            verifyNoTokenIssued();
        }
    }

    private static String eq(String value) {
        return org.mockito.ArgumentMatchers.eq(value);
    }

}
