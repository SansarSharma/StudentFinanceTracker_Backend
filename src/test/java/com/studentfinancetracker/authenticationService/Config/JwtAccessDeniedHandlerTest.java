package com.studentfinancetracker.authenticationService.Config;

import org.junit.jupiter.api.Test;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests JwtAccessDeniedHandler: a caller with the wrong role gets a JSON 403.
 */
class JwtAccessDeniedHandlerTest {

    @Test
    void wrongRole_getsAClean403Json() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        new JwtAccessDeniedHandler().handle(new MockHttpServletRequest(), response, new AccessDeniedException("wrong role"));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).isEqualTo(
                "{\"status\":403,\"error\":\"Forbidden\",\"message\":\"You do not have permission to access this resource\"}");
    }

}
