package com.studentfinancetracker.authenticationService.Config;

import com.studentfinancetracker.authenticationService.Client.Admin.AdminClient;
import com.studentfinancetracker.authenticationService.Client.Event.EventClient;
import com.studentfinancetracker.authenticationService.Client.User.UserClient;
import com.studentfinancetracker.authenticationService.Client.User.UserData;
import com.studentfinancetracker.authenticationService.Exception.AccountNotActiveException;
import com.studentfinancetracker.authenticationService.Exception.InvalidCredentialsException;
import com.studentfinancetracker.authenticationService.Service.AccountStateCache;
import com.studentfinancetracker.authenticationService.Service.AuthService;
import com.studentfinancetracker.authenticationService.Service.JwtService;
import com.studentfinancetracker.authenticationService.TestData;
import com.studentfinancetracker.testSupportService.MutableClock;

import jakarta.servlet.FilterChain;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.client.ResourceAccessException;

import java.time.Duration;

import static com.studentfinancetracker.authenticationService.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * Tests the ban window end to end without Spring: a real token, the real AccountStateCache shared
 * by the real JwtAuthenticationFilter and the real AuthService, and one clock moved by hand.
 *
 * Uses: TestData, MutableClock.
 *
 * Notes:
 *   - A user banned mid-session is refused on the first request after 30 seconds, even though the
 *     token itself is still valid.
 *   - An outage of userService serves the last known state, so it never unbans anyone and never
 *     logs an active user out.
 *   - A login writes the state it just read into the cache, so a restored user is let back in at
 *     once and a blocked login cuts off the user's other sessions at once.
 */
@Tag("authz")
class BanWindowTest {

    private MutableClock clock;
    private UserClient userClient;
    private JwtAuthenticationFilter filter;
    private AuthService authService;
    private String sansarOnesToken;
    private UserData active;
    private UserData banned;

    @BeforeEach
    void setUp() {
        TestData.createAuthData();
        active = TestData.getAuthData().sansarOne();
        banned = new UserData(active.userId(), active.username(), "BANNED");

        clock = new MutableClock();
        userClient = mock(UserClient.class);
        JwtService jwtService = new JwtService(SECRET, EXPIRY_MILLIS, clock);
        AccountStateCache cache = new AccountStateCache(userClient, clock);
        filter = new JwtAuthenticationFilter(jwtService, cache);
        authService = new AuthService(userClient, mock(AdminClient.class), mock(EventClient.class), jwtService, cache);
        sansarOnesToken = jwtService.issue(active.userId(), "USER");
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private int requestWithToken() throws Exception {
        return requestWith(sansarOnesToken);
    }

    private int requestWith(String token) throws Exception {
        SecurityContextHolder.clearContext();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/worksheets/10");
        request.setLocalPort(PUBLIC_PORT);
        request.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, mock(FilterChain.class));
        return response.getStatus();
    }

    @Test
    void banMidSession_locksTheUserOut_atTheNextRequestAfter30Seconds() throws Exception {
        when(userClient.fetchById(active.userId())).thenReturn(active);
        assertThat(requestWithToken()).isEqualTo(200);

        when(userClient.fetchById(active.userId())).thenReturn(banned);

        clock.advance(Duration.ofSeconds(29));
        assertThat(requestWithToken()).as("still inside the 30s window").isEqualTo(200);

        clock.advance(Duration.ofSeconds(1));
        assertThat(requestWithToken()).as("window over — locked out").isEqualTo(401);
    }

    @Test
    void theTokenItselfIsStillValid_theLockoutComesFromTheStateCheck() throws Exception {
        when(userClient.fetchById(active.userId())).thenReturn(banned);

        assertThat(requestWithToken()).isEqualTo(401);
        clock.advance(Duration.ofMinutes(10));
        assertThat(requestWithToken()).isEqualTo(401);
    }

    @Test
    void restoredUser_getsBackIn_afterTheWindow() throws Exception {
        when(userClient.fetchById(active.userId())).thenReturn(banned);
        assertThat(requestWithToken()).isEqualTo(401);

        when(userClient.fetchById(active.userId())).thenReturn(active);
        clock.advance(Duration.ofSeconds(30));

        assertThat(requestWithToken()).isEqualTo(200);
    }

    @Test
    void manyRequestsInsideTheWindow_costOneStateLookup() throws Exception {
        when(userClient.fetchById(active.userId())).thenReturn(active);

        for (int i = 0; i < 10; i++) {
            requestWithToken();
            clock.advance(Duration.ofSeconds(2));
        }

        verify(userClient, times(1)).fetchById(active.userId());
    }

    @Test
    void userServiceOutage_failsOpen_soActiveUsersAreNotKickedOut() throws Exception {
        when(userClient.fetchById(active.userId())).thenThrow(new ResourceAccessException("down"));

        assertThat(requestWithToken()).isEqualTo(200);
    }

    @Test
    void deletedUser_isLockedOut() throws Exception {
        when(userClient.fetchById(active.userId())).thenReturn(null);

        assertThat(requestWithToken()).isEqualTo(401);
    }

    @Test
    void bannedUser_staysLockedOut_whenUserServiceGoesDown_theOutageCannotUnbanThem() throws Exception {
        when(userClient.fetchById(active.userId())).thenReturn(banned);
        assertThat(requestWithToken()).isEqualTo(401);

        when(userClient.fetchById(active.userId())).thenThrow(new ResourceAccessException("down"));
        clock.advance(Duration.ofSeconds(30));
        assertThat(requestWithToken()).as("refresh failed — still banned").isEqualTo(401);

        clock.advance(Duration.ofMinutes(5));
        assertThat(requestWithToken()).as("a long outage changes nothing").isEqualTo(401);
    }

    @Test
    void activeUser_staysIn_throughALongOutage() throws Exception {
        when(userClient.fetchById(active.userId())).thenReturn(active);
        assertThat(requestWithToken()).isEqualTo(200);

        when(userClient.fetchById(active.userId())).thenThrow(new ResourceAccessException("down"));
        clock.advance(Duration.ofMinutes(5));

        assertThat(requestWithToken()).isEqualTo(200);
    }

    @Test
    void banIssuedDuringAnOutage_appliesAsSoonAsALookupSucceeds() throws Exception {
        when(userClient.fetchById(active.userId())).thenReturn(active);
        assertThat(requestWithToken()).isEqualTo(200);

        when(userClient.fetchById(active.userId())).thenThrow(new ResourceAccessException("down"));
        clock.advance(Duration.ofSeconds(30));
        assertThat(requestWithToken()).as("outage: last-known ACTIVE").isEqualTo(200);

        doReturn(banned).when(userClient).fetchById(active.userId());
        clock.advance(Duration.ofSeconds(30));

        assertThat(requestWithToken()).isEqualTo(401);
    }

    @Test
    void restoredUser_whoLogsInAgain_getsBackInAtOnce_withNoWaitForTheWindow() throws Exception {
        when(userClient.fetchById(active.userId())).thenReturn(banned);
        assertThat(requestWithToken()).as("banned: 'no longer active' is now cached for 30s").isEqualTo(401);

        when(userClient.verify(active.username(), RAW_PASSWORD)).thenReturn(active);
        String freshToken = authService.login(active.username(), RAW_PASSWORD);

        assertThat(requestWith(freshToken)).as("no clock advance — usable immediately").isEqualTo(200);
        verify(userClient, times(1)).fetchById(active.userId());
    }

    @Test
    void blockedLogin_cutsOffTheUsersOtherSessions_atOnce() throws Exception {
        when(userClient.fetchById(active.userId())).thenReturn(active);
        assertThat(requestWithToken()).isEqualTo(200);

        when(userClient.verify(active.username(), RAW_PASSWORD)).thenReturn(banned);
        assertThatThrownBy(() -> authService.login(active.username(), RAW_PASSWORD))
                .isInstanceOf(AccountNotActiveException.class);

        assertThat(requestWithToken()).as("no clock advance — the open session is cut off").isEqualTo(401);
    }

    @Test
    void failedLogin_changesNothing_aWrongPasswordCannotUnbanOrBanAnyone() throws Exception {
        when(userClient.fetchById(active.userId())).thenReturn(banned);
        assertThat(requestWithToken()).isEqualTo(401);

        when(userClient.verify(active.username(), WRONG_PASSWORD)).thenThrow(new InvalidCredentialsException());
        assertThatThrownBy(() -> authService.login(active.username(), WRONG_PASSWORD))
                .isInstanceOf(InvalidCredentialsException.class);

        assertThat(requestWithToken()).isEqualTo(401);
    }

}
