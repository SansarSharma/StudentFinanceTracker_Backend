package com.studentfinancetracker.authenticationService.Config;

import org.junit.jupiter.api.Test;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests JwtAuthenticationEntryPoint: an unauthenticated request to a protected path gets a JSON
 * 401.
 */
class JwtAuthenticationEntryPointTest {

    @Test
    void unauthenticatedRequest_getsAClean401Json() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new JwtAuthenticationEntryPoint().commence(new MockHttpServletRequest(), response,
                new InsufficientAuthenticationException("no token"));

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString())
                .isEqualTo("{\"status\":401,\"error\":\"Unauthorized\",\"message\":\"Authentication required\"}");
    }

}
