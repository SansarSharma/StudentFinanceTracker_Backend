package com.studentfinancetracker.authenticationService.Service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;

/**
 * Signs and checks the application's tokens. A token is a JWT signed with HMAC-SHA256 using
 * security.jwt.secret, and carries the account id (sub), the role, the issue time and the expiry
 * time. Tokens live for security.jwt.expiry-millis, one hour by default.
 *
 * Flow:
 *   1. issue: build and sign a token for an account id and a role.
 *   2. parse: verify the signature and the expiry and return the claims. An invalid or expired
 *      token throws.
 *
 * Used by: AuthService (issue), JwtAuthenticationFilter (parse).
 * Uses: Clock (ClockConfig).
 *
 * Notes:
 *   - A secret shorter than 32 bytes stops the application at startup.
 *   - Issuing and expiry checking read the same injected clock, which makes expiry testable.
 */
@Service
public class JwtService {

   private final SecretKey key;
   private final long expiryMillis;
   private final Clock clock;

   public JwtService(@Value("${security.jwt.secret}") String secret,
                     @Value("${security.jwt.expiry-millis:3600000}") long expiryMillis,
                     Clock clock) {
       this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
       this.expiryMillis = expiryMillis;
       this.clock = clock;
   }

   public String issue(Long userId, String role) {
       Instant now = clock.instant();
       return Jwts.builder()
               .subject(String.valueOf(userId))
               .claim("role", role)
               .issuedAt(Date.from(now))
               .expiration(Date.from(now.plusMillis(expiryMillis)))
               .signWith(key)
               .compact();
   }

   public Jws<Claims> parse(String token) {
       return Jwts.parser()
               .verifyWith(key)
               .clock(() -> Date.from(clock.instant()))
               .build()
               .parseSignedClaims(token);
   }

}
