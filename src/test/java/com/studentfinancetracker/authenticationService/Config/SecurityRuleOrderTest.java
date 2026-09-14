package com.studentfinancetracker.authenticationService.Config;

import com.studentfinancetracker.authenticationService.Controller.AuthController;
import com.studentfinancetracker.authenticationService.DataToObject.AuthDataToObject;
import com.studentfinancetracker.authenticationService.Exception.AuthExceptionHandler;
import com.studentfinancetracker.authenticationService.RateLimit.AuthRateLimitGuard;
import com.studentfinancetracker.authenticationService.Service.AccountStateCache;
import com.studentfinancetracker.authenticationService.Service.JwtService;

import jakarta.servlet.Filter;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.net.URI;
import java.time.Clock;
import java.util.List;
import java.util.Map;

import static com.studentfinancetracker.authenticationService.TestData.ADMIN_ONE_ID;
import static com.studentfinancetracker.authenticationService.TestData.INTERNAL_PORT;
import static com.studentfinancetracker.authenticationService.TestData.RAW_PASSWORD;
import static com.studentfinancetracker.authenticationService.TestData.SANSAR_ONE_ID;
import static com.studentfinancetracker.authenticationService.TestData.SECRET;
import static com.studentfinancetracker.authenticationService.TestData.SERVICE_TOKEN;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests the real SecurityConfig rule order through the real security filter chain: the JWT filter,
 * the service-token filter, the entry point and the access-denied handler. Stub endpoints stand in
 * for the actuator endpoints and for GET /internal/users and answer 200 to anything that reaches
 * them, so a request security lets through can never be mistaken for a refusal.
 *
 * Flow:
 *   1. Actuator: the health check, and a health group below it, is reached with no token and
 *      answers only the overall status. Every other actuator path (the index page, env, heapdump,
 *      beans) is refused: 401 with no token, 403 with a USER or an ADMIN token.
 *   2. Roles: an ADMIN token on /users/me and a USER token on /admin/users are 403, no token on
 *      /worksheets is 401, and POST /auth/login needs no token.
 *   3. /internal on the public port: 401 with no token and 401 with only a service token, which is
 *      honoured on the internal port only, for the plain path and for an encoded spelling of it. A
 *      USER token is 401 on the plain path, because a JWT is never read under /internal, and 403 on
 *      the encoded spelling, where the token is read and the first rule refuses it.
 *   4. The first rule on its own: a request on the public port that already carries ROLE_SERVICE
 *      is still refused with 403 on every spelling of /internal (encoded letters, upper or mixed
 *      case, /internal itself), and a USER token on an upper- or mixed-case spelling is refused by
 *      that rule instead of reaching Spring MVC.
 *   5. Spellings the firewall refuses (an encoded percent sign, a dot segment) are 400 and never
 *      reach the rules.
 *   6. The other two barriers, on the internal port: the right service token reaches
 *      /internal/users; no token, a wrong token, a USER token or an encoded path is 401.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - The context is plain Spring MVC and Spring Security, without Spring Boot, so the real
 *     actuator and internal endpoints do not exist here. The stubs prove what security does; what
 *     the real health endpoint returns is checked against the running application.
 *   - No token is 401 and a token without the right role is 403: an anonymous request is refused
 *     through the entry point, never through the access-denied handler.
 *   - Requests arrive on MockMvc's default port, which is not the internal port, unless the test
 *     moves them to the internal port.
 *   - Step 4 places ROLE_SERVICE in the request's security context before the chain runs. That
 *     stands in for a misconfiguration in which something other than the service-token filter
 *     granted the role. The SERVICE rule would then let the request through, so only the first
 *     rule can refuse it; the same request on the internal port reaches the stub, which shows the
 *     role really was in place.
 *   - Paths are passed as URIs so MockMvc sends them exactly as written, without encoding the
 *     percent sign a second time.
 */
@SpringJUnitWebConfig(SecurityRuleOrderTest.TestConfig.class)
@TestPropertySource(properties = {
        "security.jwt.secret=" + SECRET,
        "security.service-token=" + SERVICE_TOKEN,
        "server.internal-port=" + INTERNAL_PORT
})
@Tag("authz")
class SecurityRuleOrderTest {

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, JwtAuthenticationFilter.class, ServiceTokenAuthenticationFilter.class,
            JwtAuthenticationEntryPoint.class, JwtAccessDeniedHandler.class, JwtService.class,
            AuthController.class, AuthExceptionHandler.class, StubEndpoints.class})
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

    @RestController
    public static class StubEndpoints {

        @GetMapping({"/actuator/health", "/actuator/health/{group}"})
        public Map<String, String> health() {
            return Map.of("status", "UP");
        }

        @GetMapping({"/actuator", "/actuator/env", "/actuator/heapdump", "/actuator/beans"})
        public Map<String, String> anyOtherActuatorEndpoint() {
            return Map.of("reached", "true");
        }

        @GetMapping("/internal/users")
        public Map<String, String> internalUsers() {
            return Map.of("reached", "true");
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

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        reset(accountStateCache, authDataToObject);
        when(accountStateCache.isActive(anyLong())).thenReturn(true);
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class))
                .build();
    }

    private String bearer(Long id, String role) {
        return "Bearer " + jwtService.issue(id, role);
    }

    private static MockHttpServletRequestBuilder getExactly(String path) {
        return get(URI.create(path));
    }

    private static RequestPostProcessor onTheInternalPort() {
        return request -> {
            request.setLocalPort(INTERNAL_PORT);
            return request;
        };
    }

    private static RequestPostProcessor withRoleServiceAlreadyGranted() {
        return request -> {
            var authentication = new UsernamePasswordAuthenticationToken(
                    "service", null, List.of(new SimpleGrantedAuthority("ROLE_SERVICE")));
            request.setAttribute(RequestAttributeSecurityContextRepository.DEFAULT_REQUEST_ATTR_NAME,
                    new SecurityContextImpl(authentication));
            return request;
        };
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/health", "/actuator/health/liveness"})
    void healthCheck_withNoToken_isReached_andAnswersOnlyTheStatus(String path) throws Exception {
        mvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator", "/actuator/env", "/actuator/heapdump", "/actuator/beans"})
    void anyOtherActuatorPath_withNoToken_is401(String path) throws Exception {
        mvc.perform(get(path))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator", "/actuator/env", "/actuator/heapdump", "/actuator/beans"})
    void anyOtherActuatorPath_withAUserToken_is403(String path) throws Exception {
        mvc.perform(get(path).header("Authorization", bearer(SANSAR_ONE_ID, "USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator", "/actuator/env", "/actuator/heapdump", "/actuator/beans"})
    void anyOtherActuatorPath_withAnAdminToken_is403(String path) throws Exception {
        mvc.perform(get(path).header("Authorization", bearer(ADMIN_ONE_ID, "ADMIN")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void adminToken_onUsersMe_is403() throws Exception {
        mvc.perform(get("/users/me").header("Authorization", bearer(ADMIN_ONE_ID, "ADMIN")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void userToken_onAdminUsers_is403() throws Exception {
        mvc.perform(get("/admin/users").header("Authorization", bearer(SANSAR_ONE_ID, "USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void noToken_onWorksheets_is401() throws Exception {
        mvc.perform(get("/worksheets"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void login_isReachedWithNoToken() throws Exception {
        mvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"sansarone\",\"password\":\"" + RAW_PASSWORD + "\"}"))
                .andExpect(status().isOk());

        verify(authDataToObject).login(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/internal/users", "/%69nternal/users"})
    void internalPath_onThePublicPort_withNoToken_is401(String path) throws Exception {
        mvc.perform(getExactly(path))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void internalPath_onThePublicPort_withAUserToken_isNotRead_andIs401() throws Exception {
        mvc.perform(getExactly("/internal/users").header("Authorization", bearer(SANSAR_ONE_ID, "USER")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void encodedInternalPath_onThePublicPort_withAUserToken_is403() throws Exception {
        mvc.perform(getExactly("/%69nternal/users").header("Authorization", bearer(SANSAR_ONE_ID, "USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/internal/users", "/%69nternal/users"})
    void internalPath_onThePublicPort_withOnlyAServiceToken_is401_becauseTheTokenCountsOnTheInternalPortOnly(
            String path) throws Exception {
        mvc.perform(getExactly(path).header("X-Service-Token", SERVICE_TOKEN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/internal/users", "/internal", "/%69nternal/users", "/%69%6E%74%65%72%6E%61%6C/users",
            "/%49nternal/users", "/INTERNAL/users", "/Internal/users"})
    void anySpellingOfInternal_onThePublicPort_isRefusedByTheFirstRule_evenWithRoleServiceAlreadyGranted(
            String path) throws Exception {
        mvc.perform(getExactly(path).with(withRoleServiceAlreadyGranted()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/INTERNAL/users", "/Internal/users", "/%49nternal/users"})
    void upperOrMixedCaseInternal_onThePublicPort_withAUserToken_isRefusedByTheFirstRule_notPassedToSpringMvc(
            String path) throws Exception {
        mvc.perform(getExactly(path).header("Authorization", bearer(SANSAR_ONE_ID, "USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/%2569nternal/users", "/public/../internal/users"})
    void spellingsTheFirewallRefuses_are400_andNeverReachTheRules(String path) throws Exception {
        mvc.perform(getExactly(path).header("X-Service-Token", SERVICE_TOKEN))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rightServiceToken_onTheInternalPort_reachesTheInternalApi() throws Exception {
        mvc.perform(getExactly("/internal/users").with(onTheInternalPort()).header("X-Service-Token", SERVICE_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reached").value("true"));
    }

    @Test
    void roleServiceAlreadyGranted_onTheInternalPort_reachesTheInternalApi() throws Exception {
        mvc.perform(getExactly("/internal/users").with(onTheInternalPort()).with(withRoleServiceAlreadyGranted()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reached").value("true"));
    }

    @Test
    void noServiceToken_onTheInternalPort_is401() throws Exception {
        mvc.perform(getExactly("/internal/users").with(onTheInternalPort()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void wrongServiceToken_onTheInternalPort_is401() throws Exception {
        mvc.perform(getExactly("/internal/users").with(onTheInternalPort())
                        .header("X-Service-Token", SERVICE_TOKEN + "-wrong"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void userToken_onTheInternalPort_isNotRead_andIs401() throws Exception {
        mvc.perform(getExactly("/internal/users").with(onTheInternalPort())
                        .header("Authorization", bearer(SANSAR_ONE_ID, "USER")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void rightServiceToken_onTheInternalPort_withAnEncodedPath_isNotGrantedTheRole_andIs401() throws Exception {
        mvc.perform(getExactly("/%69nternal/users").with(onTheInternalPort()).header("X-Service-Token", SERVICE_TOKEN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

}
