package com.studentfinancetracker.authenticationService.Config;

import com.studentfinancetracker.authenticationService.Service.AccountStateCache;
import com.studentfinancetracker.authenticationService.Service.JwtService;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Authenticates a request from its 'Authorization: Bearer' token. On success the security context
 * holds the account id as the principal and the token's role as its authority; controllers read the
 * id with @AuthenticationPrincipal.
 *
 * Flow:
 *   1. If the request is already authenticated (the service-token filter ran first), do nothing. A
 *      bad Bearer token must never replace an existing authentication.
 *   2. If the path is under /internal/, do nothing: that API is authenticated by the service token
 *      only.
 *   3. If there is no Bearer token, do nothing; a protected path then answers 401.
 *   4. Verify the token's signature and expiry. An invalid token leaves the request
 *      unauthenticated.
 *   5. For a USER token, ask AccountStateCache whether the account is still active. If not, answer
 *      401 'Your account is no longer active' and stop. ADMIN tokens are not checked: admins have
 *      no account state.
 *   6. Store the account id and the role in the security context and continue.
 *
 * Used by: the security filter chain built by SecurityConfig.
 * Uses: JwtService, AccountStateCache.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

   private final JwtService jwtService;
   private final AccountStateCache accountStateCache;

   public JwtAuthenticationFilter(JwtService jwtService, AccountStateCache accountStateCache) {
       this.jwtService = jwtService;
       this.accountStateCache = accountStateCache;
   }

   @Override
   protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
           throws ServletException, IOException {

       if (SecurityContextHolder.getContext().getAuthentication() != null) {
           chain.doFilter(request, response);
           return;
       }

       if (request.getRequestURI().startsWith("/internal/")) {
           chain.doFilter(request, response);
           return;
       }

       String header = request.getHeader("Authorization");

       if (header != null && header.startsWith("Bearer ")) {
           String token = header.substring(7);
           try {
               Jws<Claims> jws = jwtService.parse(token);
               Claims claims = jws.getPayload();
               Long userId = Long.valueOf(claims.getSubject());
               String role = claims.get("role", String.class);

               if ("USER".equals(role) && !accountStateCache.isActive(userId)) {
                   writeUnauthorized(response);
                   return;
               }

               var authorities = List.of(new SimpleGrantedAuthority("ROLE_" + role));
               var authentication = new UsernamePasswordAuthenticationToken(userId, null, authorities);
               SecurityContextHolder.getContext().setAuthentication(authentication);
           } catch (Exception e) {
               // Invalid, expired or tampered token: stay unauthenticated; protected paths then answer 401.
           }
       }
       chain.doFilter(request, response);
   }

   private void writeUnauthorized(HttpServletResponse response) throws IOException {
       response.setStatus(HttpStatus.UNAUTHORIZED.value());
       response.setContentType(MediaType.APPLICATION_JSON_VALUE);
       response.getWriter().write(
               "{\"status\":401,\"error\":\"Unauthorized\",\"message\":\"Your account is no longer active\"}");
   }

}
