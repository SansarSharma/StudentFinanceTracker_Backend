package com.studentfinancetracker.authenticationService.Config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

/**
 * Authenticates service-to-service calls. A request gets ROLE_SERVICE only if all three hold: it
 * arrived on the internal port, its path is under /internal/, and its X-Service-Token header equals
 * security.service-token. The token is compared in constant time.
 *
 * Used by: the security filter chain built by SecurityConfig.
 *
 * Notes:
 *   - The role is never granted on the public port, so a leaked token cannot be used from outside
 *     the host.
 *   - A service token that is blank or shorter than 32 bytes stops the application at startup.
 */
@Component
public class ServiceTokenAuthenticationFilter extends OncePerRequestFilter {

   private static final String HEADER = "X-Service-Token";
   private static final int MIN_TOKEN_BYTES = 32;

   private final byte[] expected;
   private final int internalPort;

   public ServiceTokenAuthenticationFilter(@Value("${security.service-token}") String serviceToken,
                                           @Value("${server.internal-port}") int internalPort) {
       if (serviceToken == null || serviceToken.isBlank()) {
           throw new IllegalStateException("security.service-token must be set (blank is not permitted)");
       }
       byte[] bytes = serviceToken.getBytes(StandardCharsets.UTF_8);
       if (bytes.length < MIN_TOKEN_BYTES) {
           throw new IllegalStateException(
                   "security.service-token must be at least " + MIN_TOKEN_BYTES + " bytes (was " + bytes.length + ")");
       }
       this.expected = bytes;
       this.internalPort = internalPort;
   }

   @Override
   protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
           throws ServletException, IOException {

       if (request.getLocalPort() == internalPort && request.getRequestURI().startsWith("/internal/")) {
           String provided = request.getHeader(HEADER);
           if (provided != null && MessageDigest.isEqual(provided.getBytes(StandardCharsets.UTF_8), expected)) {
               var authentication = new UsernamePasswordAuthenticationToken(
                       "service", null, List.of(new SimpleGrantedAuthority("ROLE_SERVICE")));
               SecurityContextHolder.getContext().setAuthentication(authentication);
           }
       }
       chain.doFilter(request, response);
   }

}
