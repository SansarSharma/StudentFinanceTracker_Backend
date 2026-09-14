package com.studentfinancetracker.authenticationService.Config;

import jakarta.servlet.FilterChain;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import static com.studentfinancetracker.authenticationService.TestData.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * Tests ServiceTokenAuthenticationFilter: ROLE_SERVICE is granted only for the right token, on the
 * internal port, for an /internal path, and a blank or short configured token stops the application
 * at startup.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - The filter never blocks a request itself; the access rules in SecurityConfig decide.
 *   - The right token on the public port grants nothing, so a leaked token is useless from outside
 *     the host.
 */
@Tag("authz")
class ServiceTokenAuthenticationFilterTest {

    private ServiceTokenAuthenticationFilter filter;
    private FilterChain chain;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        filter = new ServiceTokenAuthenticationFilter(SERVICE_TOKEN, INTERNAL_PORT);
        chain = mock(FilterChain.class);
        response = new MockHttpServletResponse();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletRequest request(int port, String path, String token) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setLocalPort(port);
        if (token != null) {
            request.addHeader("X-Service-Token", token);
        }
        return request;
    }

    private Authentication runAndGetAuthentication(MockHttpServletRequest request) throws Exception {
        filter.doFilter(request, response, chain);
        verify(chain, times(1)).doFilter(request, response);
        return SecurityContextHolder.getContext().getAuthentication();
    }

    @Nested
    class Granting {

        @Test
        void rightToken_onTheInternalPort_forAnInternalPath_grantsRoleService() throws Exception {
            Authentication result = runAndGetAuthentication(request(INTERNAL_PORT, "/internal/users/5", SERVICE_TOKEN));

            assertThat(result.getPrincipal()).isEqualTo("service");
            assertThat(result.getAuthorities()).extracting(GrantedAuthority::getAuthority).containsExactly("ROLE_SERVICE");
        }

        @Test
        void rightToken_onThePublicPort_grantsNothing() throws Exception {
            assertThat(runAndGetAuthentication(request(PUBLIC_PORT, "/internal/users/5", SERVICE_TOKEN))).isNull();
        }

        @Test
        void rightToken_onANonInternalPath_grantsNothing() throws Exception {
            assertThat(runAndGetAuthentication(request(INTERNAL_PORT, "/worksheets/10", SERVICE_TOKEN))).isNull();
        }

        @Test
        void pathThatOnlyStartsWithTheWordInternal_grantsNothing() throws Exception {
            assertThat(runAndGetAuthentication(request(INTERNAL_PORT, "/internalish/users", SERVICE_TOKEN))).isNull();
        }

        @Test
        void missingHeader_grantsNothing() throws Exception {
            assertThat(runAndGetAuthentication(request(INTERNAL_PORT, "/internal/users/5", null))).isNull();
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.authenticationService.TestData#wrongServiceTokens")
        void wrongToken_grantsNothing(String wrongToken) throws Exception {
            assertThat(runAndGetAuthentication(request(INTERNAL_PORT, "/internal/users/5", wrongToken))).isNull();
        }
    }

    @Nested
    class StartupCheck {

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.authenticationService.TestData#badServiceTokenConfigs")
        void blankOrShortToken_refusesToStart(String configured, String expectedMessage) {
            assertThatThrownBy(() -> new ServiceTokenAuthenticationFilter(configured, INTERNAL_PORT))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining(expectedMessage);
        }

        @Test
        void tokenOfExactly32Bytes_isAccepted_measuredInBytesNotCharacters() {
            assertThatCode(() -> new ServiceTokenAuthenticationFilter("s".repeat(32), INTERNAL_PORT)).doesNotThrowAnyException();
            assertThatCode(() -> new ServiceTokenAuthenticationFilter("é".repeat(16), INTERNAL_PORT)).doesNotThrowAnyException();
        }
    }

}
