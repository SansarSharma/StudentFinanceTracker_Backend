package com.studentfinancetracker.authenticationService.Config;

import com.studentfinancetracker.authenticationService.Controller.AuthController;
import com.studentfinancetracker.authenticationService.DataToObject.AuthDataToObject;
import com.studentfinancetracker.authenticationService.DataToObject.Request.DeleteAccountRequest;
import com.studentfinancetracker.authenticationService.Exception.AuthExceptionHandler;
import com.studentfinancetracker.authenticationService.RateLimit.AuthRateLimitGuard;
import com.studentfinancetracker.authenticationService.Service.AccountStateCache;
import com.studentfinancetracker.authenticationService.Service.JwtService;

import jakarta.servlet.Filter;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.time.Clock;

import static com.studentfinancetracker.authenticationService.TestData.ADMIN_ONE_ID;
import static com.studentfinancetracker.authenticationService.TestData.INTERNAL_PORT;
import static com.studentfinancetracker.authenticationService.TestData.RAW_PASSWORD;
import static com.studentfinancetracker.authenticationService.TestData.SANSAR_ONE_ID;
import static com.studentfinancetracker.authenticationService.TestData.SECRET;
import static com.studentfinancetracker.authenticationService.TestData.SERVICE_TOKEN;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests the real SecurityConfig rule order for POST /account/delete through the real security
 * filter chain: the JWT filter, the service-token filter, the entry point and the access-denied
 * handler, in front of the real AuthController. Only AuthDataToObject, the rate-limit guard and the
 * account-state lookup are mocks.
 *
 * Flow:
 *   1. An ADMIN token is refused with 403 and the deletion is never reached.
 *   2. No token, or a broken one, is refused with 401.
 *   3. A USER token reaches the controller, which answers 204 and passes on the token's id.
 *   4. A USER token whose account is no longer active, as after a deletion, is refused with 401
 *      by the JWT filter.
 *   5. POST /auth/login still works without a token, so the paths written in full on
 *      AuthController did not move it out of the token-less rule.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - /account/** has no rule of its own: it falls under anyRequest().hasRole("USER"). This test
 *     pins that, so a future rule placed above it cannot open the endpoint to admins, and pins
 *     that the deletion is not under /auth/**, which is let through without a token.
 *   - The context is plain Spring MVC and Spring Security, without Spring Boot, so no application
 *     beans outside the list in TestConfig are started.
 */
@SpringJUnitWebConfig(AccountDeleteSecurityTest.TestConfig.class)
@TestPropertySource(properties = {
        "security.jwt.secret=" + SECRET,
        "security.service-token=" + SERVICE_TOKEN,
        "server.internal-port=" + INTERNAL_PORT
})
@Tag("authz")
class AccountDeleteSecurityTest {

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, JwtAuthenticationFilter.class, ServiceTokenAuthenticationFilter.class,
            JwtAuthenticationEntryPoint.class, JwtAccessDeniedHandler.class, JwtService.class,
            AuthController.class, AuthExceptionHandler.class})
    static class TestConfig {

        @Bean
        Clock clock() {
            return Clock.systemUTC();
        }

        @Bean
        AccountStateCache accountStateCache() {
            return mock(AccountStateCache.class);
        }

        @Bean
        AuthDataToObject authDataToObject() {
            return mock(AuthDataToObject.class);
        }

        @Bean
        AuthRateLimitGuard authRateLimitGuard() {
            return mock(AuthRateLimitGuard.class);
        }
    }

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private AccountStateCache accountStateCache;

    @Autowired
    private AuthDataToObject authDataToObject;

    @Autowired
    private AuthRateLimitGuard rateLimitGuard;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        reset(accountStateCache, authDataToObject, rateLimitGuard);
        when(accountStateCache.isActive(anyLong())).thenReturn(true);
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
    }

    private static MockHttpServletRequestBuilder deleteAccount() {
        return post("/account/delete")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"" + RAW_PASSWORD + "\"}");
    }

    private String bearer(Long id, String role) {
        return "Bearer " + jwtService.issue(id, role);
    }

    @Test
    void adminToken_is403_andTheDeletionIsNeverReached() throws Exception {
        mvc.perform(deleteAccount().header("Authorization", bearer(ADMIN_ONE_ID, "ADMIN")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verify(authDataToObject, never()).deleteAccount(anyLong(), any());
    }

    @Test
    void noToken_is401() throws Exception {
        mvc.perform(deleteAccount())
                .andExpect(status().isUnauthorized());

        verify(authDataToObject, never()).deleteAccount(anyLong(), any());
    }

    @Test
    void aTamperedToken_is401() throws Exception {
        mvc.perform(deleteAccount().header("Authorization", bearer(SANSAR_ONE_ID, "USER") + "x"))
                .andExpect(status().isUnauthorized());

        verify(authDataToObject, never()).deleteAccount(anyLong(), any());
    }

    @Test
    void userToken_is204_andTheDeletionGetsTheTokensId() throws Exception {
        mvc.perform(deleteAccount().header("Authorization", bearer(SANSAR_ONE_ID, "USER")))
                .andExpect(status().isNoContent());

        verify(authDataToObject).deleteAccount(SANSAR_ONE_ID, new DeleteAccountRequest(RAW_PASSWORD));
    }

    @Test
    void userToken_ofAnAccountNoLongerActive_is401_soADeletedUsersOtherSessionsStop() throws Exception {
        when(accountStateCache.isActive(SANSAR_ONE_ID)).thenReturn(false);

        mvc.perform(deleteAccount().header("Authorization", bearer(SANSAR_ONE_ID, "USER")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Your account is no longer active"));

        verify(authDataToObject, never()).deleteAccount(anyLong(), any());
    }

    @Test
    void userToken_withABlankPassword_is400_beforeTheDeletionIsReached() throws Exception {
        mvc.perform(post("/account/delete")
                        .header("Authorization", bearer(SANSAR_ONE_ID, "USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"));

        verify(authDataToObject, never()).deleteAccount(anyLong(), any());
    }

    @Test
    void userToken_isRateLimitedByTheTokensId() throws Exception {
        mvc.perform(deleteAccount().header("Authorization", bearer(SANSAR_ONE_ID, "USER")))
                .andExpect(status().isNoContent());

        verify(rateLimitGuard).checkAccountDelete(SANSAR_ONE_ID);
    }

    @Test
    void login_stillNeedsNoToken() throws Exception {
        mvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"sansarone\",\"password\":\"" + RAW_PASSWORD + "\"}"))
                .andExpect(status().isOk());

        verify(authDataToObject).login(any());
    }

    @Test
    void getOnTheDeletePath_isNotADeletion() throws Exception {
        mvc.perform(get("/account/delete").header("Authorization", bearer(SANSAR_ONE_ID, "USER")))
                .andExpect(status().isMethodNotAllowed());

        verify(authDataToObject, never()).deleteAccount(anyLong(), any());
    }

}
