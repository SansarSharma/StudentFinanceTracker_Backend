package com.studentfinancetracker.authenticationService.Config;

import com.studentfinancetracker.authenticationService.Service.AccountStateCache;
import com.studentfinancetracker.authenticationService.Service.JwtService;
import com.studentfinancetracker.testSupportService.MutableClock;

import jakarta.servlet.FilterChain;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Duration;
import java.util.List;

import static com.studentfinancetracker.authenticationService.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/**
 * Tests JwtAuthenticationFilter with a real JwtService, so signatures are really checked, and the
 * AccountStateCache mocked.
 *
 * Uses: TestData, MutableClock.
 *
 * Notes:
 *   - Admin 1 and user 1 share the subject 1; the role claim alone keeps them apart, so an admin
 *     token never gets ROLE_USER and is never checked against the account-state cache.
 *   - /internal paths are authenticated by the service token only, so a Bearer token there is
 *     ignored, even a valid one.
 *   - An existing service authentication must survive a bad Bearer token and a banned user's token.
 */
@ExtendWith(MockitoExtension.class)
@Tag("authz")
class JwtAuthenticationFilterTest {

    @Mock
    private AccountStateCache accountStateCache;

    @Mock
    private FilterChain chain;

    private MutableClock clock;
    private JwtService jwtService;
    private JwtAuthenticationFilter filter;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        clock = new MutableClock();
        jwtService = new JwtService(SECRET, EXPIRY_MILLIS, clock);
        filter = new JwtAuthenticationFilter(jwtService, accountStateCache);
        response = new MockHttpServletResponse();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletRequest request(String path, String authorizationHeader) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setLocalPort(PUBLIC_PORT);
        if (authorizationHeader != null) {
            request.addHeader("Authorization", authorizationHeader);
        }
        return request;
    }

    private void run(MockHttpServletRequest request) throws Exception {
        filter.doFilter(request, response, chain);
    }

    private static Authentication current() {
        return SecurityContextHolder.getContext().getAuthentication();
    }

    private static List<String> roles(Authentication authentication) {
        return authentication.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
    }

    @Test
    void activeUserToken_becomesUserPrincipal_withOnlyRoleUser() throws Exception {
        when(accountStateCache.isActive(SANSAR_ONE_ID)).thenReturn(true);
        MockHttpServletRequest request = request("/worksheets/10", "Bearer " + jwtService.issue(SANSAR_ONE_ID, "USER"));

        run(request);

        assertThat(current().getPrincipal()).isEqualTo(SANSAR_ONE_ID);
        assertThat(roles(current())).containsExactly("ROLE_USER");
        verify(chain, times(1)).doFilter(request, response);
    }

    @Test
    void adminToken_forId1_getsOnlyRoleAdmin_neverRoleUser_andSkipsTheBanCheck() throws Exception {
        MockHttpServletRequest request = request("/admin/users", "Bearer " + jwtService.issue(ADMIN_ONE_ID, "ADMIN"));

        run(request);

        assertThat(current().getPrincipal()).isEqualTo(ADMIN_ONE_ID);
        assertThat(roles(current())).containsExactly("ROLE_ADMIN").doesNotContain("ROLE_USER");
        verifyNoInteractions(accountStateCache);
    }

    @Test
    void bannedUsersToken_gets401_andTheRequestGoesNoFurther() throws Exception {
        when(accountStateCache.isActive(SANSAR_ONE_ID)).thenReturn(false);
        MockHttpServletRequest request = request("/worksheets/10", "Bearer " + jwtService.issue(SANSAR_ONE_ID, "USER"));

        run(request);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("Your account is no longer active");
        assertThat(current()).isNull();
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    void noAuthorizationHeader_staysAnonymous() throws Exception {
        MockHttpServletRequest request = request("/worksheets/10", null);

        run(request);

        assertThat(current()).isNull();
        verify(chain, times(1)).doFilter(request, response);
        verifyNoInteractions(accountStateCache);
    }

    @Test
    void nonBearerHeader_staysAnonymous() throws Exception {
        run(request("/worksheets/10", "Basic c2Fuc2Fyb25lOnBhc3N3b3Jk"));

        assertThat(current()).isNull();
    }

    @Test
    void expiredToken_staysAnonymous_soTheChainReturns401() throws Exception {
        String token = jwtService.issue(SANSAR_ONE_ID, "USER");
        clock.advance(Duration.ofMillis(EXPIRY_MILLIS).plusSeconds(1));
        MockHttpServletRequest request = request("/worksheets/10", "Bearer " + token);

        run(request);

        assertThat(current()).isNull();
        verify(chain, times(1)).doFilter(request, response);
        verifyNoInteractions(accountStateCache);
    }

    @Test
    void tokenFromAnotherSecret_staysAnonymous() throws Exception {
        run(request("/admin/users", "Bearer " + signedToken(OTHER_SECRET, ADMIN_ONE_ID, "ADMIN", clock.instant())));

        assertThat(current()).isNull();
    }

    @Test
    void userTokenRewrittenToAdmin_staysAnonymous() throws Exception {
        String forged = withRoleChangedTo(jwtService.issue(SANSAR_ONE_ID, "USER"), "ADMIN");

        run(request("/admin/users", "Bearer " + forged));

        assertThat(current()).isNull();
    }

    @Test
    void unsignedAdminToken_staysAnonymous() throws Exception {
        run(request("/admin/users", "Bearer " + unsignedToken(ADMIN_ONE_ID, "ADMIN")));

        assertThat(current()).isNull();
    }

    @Test
    void emptyBearer_staysAnonymous() throws Exception {
        run(request("/worksheets/10", "Bearer "));

        assertThat(current()).isNull();
    }

    @Test
    void internalPaths_neverProcessABearer_evenAValidOne() throws Exception {
        MockHttpServletRequest request = request("/internal/users/5", "Bearer " + jwtService.issue(SANSAR_ONE_ID, "USER"));

        run(request);

        assertThat(current()).isNull();
        verify(chain, times(1)).doFilter(request, response);
        verifyNoInteractions(accountStateCache);
    }

    @Test
    void existingServiceAuthentication_isNeverWipedByAGarbageBearer() throws Exception {
        Authentication service = new UsernamePasswordAuthenticationToken(
                "service", null, List.of(new SimpleGrantedAuthority("ROLE_SERVICE")));
        SecurityContextHolder.getContext().setAuthentication(service);

        run(request("/worksheets/10", "Bearer garbage"));

        assertThat(current()).isSameAs(service);
    }

    @Test
    void existingServiceAuthentication_isNeverWipedByABannedUsersToken() throws Exception {
        Authentication service = new UsernamePasswordAuthenticationToken(
                "service", null, List.of(new SimpleGrantedAuthority("ROLE_SERVICE")));
        SecurityContextHolder.getContext().setAuthentication(service);

        run(request("/worksheets/10", "Bearer " + jwtService.issue(SANSAR_ONE_ID, "USER")));

        assertThat(current()).isSameAs(service);
        assertThat(response.getStatus()).isEqualTo(200);
        verify(accountStateCache, never()).isActive(anyLong());
    }

}
