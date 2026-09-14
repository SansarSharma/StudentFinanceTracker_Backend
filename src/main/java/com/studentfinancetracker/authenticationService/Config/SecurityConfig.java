package com.studentfinancetracker.authenticationService.Config;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.util.matcher.RequestMatcher;

import java.util.Locale;

/**
 * The application's access rules. Requests are stateless: each one is authenticated from the token
 * it carries, there are no sessions, and CSRF protection is off because no cookies are used.
 *
 * Rules, first match wins:
 *   - /internal and everything below it, on any port other than the internal one: denied. The path
 *     is checked after it has been decoded and normalised, and without regard to case, so
 *     /%69nternal/..., /INTERNAL/... and /internal itself are denied as well.
 *   - /auth/**, /error, the API documentation pages and the health check (/actuator/health and
 *     the paths below it): open to everyone.
 *   - Every other /actuator/** path: denied, whatever the token.
 *   - /internal/**: ROLE_SERVICE, which only a valid service token on the internal port grants.
 *   - /admin/**: ROLE_ADMIN.
 *   - Everything else: ROLE_USER.
 *
 * Used by: Spring Security, at startup.
 * Uses: ServiceTokenAuthenticationFilter and JwtAuthenticationFilter (run in that order before the
 *       rules are applied), JwtAuthenticationEntryPoint (401), JwtAccessDeniedHandler (403), and
 *       the CORS policy from systemService's CorsConfig.
 *
 * Notes:
 *   - Users and admins live in separate tables with independent ids. Keeping their paths apart by
 *     role means the id in a user token is never read as an admin id, or the other way round.
 *   - /error is open so that a request failing before it reaches a controller is answered with its
 *     real status instead of 401.
 *   - The first rule holds on its own: it refuses an /internal request on the public port even if
 *     the request somehow carried ROLE_SERVICE. The service-token filter and the SERVICE rule are
 *     the other two barriers in front of /internal.
 *   - The health check is open so the hosting platform's probe works without a token. It answers
 *     only the overall status: application.yaml exposes no other actuator endpoint over HTTP and
 *     hides the health details.
 *   - The rest of /actuator/** is denied here as well, so a change to the exposure setting alone
 *     cannot publish env, heapdump or beans. A request with no token gets 401 and a request with
 *     any token gets 403, like every other refusal.
 */
@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   JwtAuthenticationFilter jwtAuthenticationFilter,
                                                   ServiceTokenAuthenticationFilter serviceTokenAuthenticationFilter,
                                                   JwtAuthenticationEntryPoint entryPoint,
                                                   JwtAccessDeniedHandler accessDeniedHandler,
                                                   @Value("${server.internal-port}") int internalPort) throws Exception {

        RequestMatcher internalOnPublicPort = request ->
                request.getLocalPort() != internalPort && isInternalPath(request);

        http
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(internalOnPublicPort).denyAll()
                        .requestMatchers("/auth/**", "/error", "/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**",
                                "/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/actuator/**").denyAll()
                        .requestMatchers("/internal/**").hasRole("SERVICE")
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .anyRequest().hasRole("USER"))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .addFilterBefore(serviceTokenAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    /**
     * Whether the request's path is /internal or lies below it.
     *
     * Rules:
     *   - The path is the servlet path plus the path info, which the servlet container hands over
     *     already percent-decoded and normalised. The raw request URI is not used, because
     *     /%69nternal/users would not start with /internal/ there.
     *   - The security firewall has already refused encoded slashes, dot segments, double slashes
     *     and encoded percent signs before this runs, so decoding once is enough.
     *   - The comparison ignores case, so no spelling of /internal can pass this rule.
     */
    private static boolean isInternalPath(HttpServletRequest request) {
        String pathInfo = request.getPathInfo();
        String path = (request.getServletPath() + (pathInfo == null ? "" : pathInfo)).toLowerCase(Locale.ROOT);
        return path.equals("/internal") || path.startsWith("/internal/");
    }

}