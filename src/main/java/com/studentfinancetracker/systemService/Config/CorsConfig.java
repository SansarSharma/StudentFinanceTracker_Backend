package com.studentfinancetracker.systemService.Config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * Cross-origin policy for the browser frontend. One origin is allowed, read from
 * CORS_ALLOWED_ORIGIN (http://localhost:4200 when unset), with the methods GET, POST, PUT, DELETE
 * and OPTIONS and any request header.
 *
 * Used by: authenticationService's SecurityConfig. Spring Security applies CORS inside its filter
 *          chain and finds this policy by the bean name corsConfigurationSource, so the method name
 *          must not change.
 *
 * Notes:
 *   - Content-Disposition is exposed so the frontend can read the filename of a CSV export.
 *   - Credentials are not allowed: authentication uses a Bearer header, not cookies.
 */
@Configuration
public class CorsConfig {
   @Bean
   public CorsConfigurationSource corsConfigurationSource(
           @Value("${CORS_ALLOWED_ORIGIN:http://localhost:4200}") String allowedOrigin) {
       CorsConfiguration configuration = new CorsConfiguration();
       configuration.setAllowedOrigins(List.of(allowedOrigin));
       configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
       configuration.setAllowedHeaders(List.of("*"));
       configuration.setExposedHeaders(List.of("Content-Disposition"));

       UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
       source.registerCorsConfiguration("/**", configuration);
       return source;
   }

}
