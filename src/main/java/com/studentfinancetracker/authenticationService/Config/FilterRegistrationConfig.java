package com.studentfinancetracker.authenticationService.Config;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Stops Spring Boot from registering the two security filters a second time. Both are Spring beans
 * and are placed into the security filter chain by SecurityConfig; Spring Boot would also register
 * any filter bean as a plain servlet filter for every request, outside that chain. Disabling the
 * automatic registration leaves each filter running exactly once, at its intended position.
 *
 * Used by: Spring Boot, at startup.
 * Uses: JwtAuthenticationFilter, ServiceTokenAuthenticationFilter.
 */
@Configuration
public class FilterRegistrationConfig {

   @Bean
   public FilterRegistrationBean<JwtAuthenticationFilter> disableJwtFilterServletRegistration(
           JwtAuthenticationFilter filter) {
       FilterRegistrationBean<JwtAuthenticationFilter> registration = new FilterRegistrationBean<>(filter);
       registration.setEnabled(false);
       return registration;
   }

   @Bean
   public FilterRegistrationBean<ServiceTokenAuthenticationFilter> disableServiceTokenFilterServletRegistration(
           ServiceTokenAuthenticationFilter filter) {
       FilterRegistrationBean<ServiceTokenAuthenticationFilter> registration = new FilterRegistrationBean<>(filter);
       registration.setEnabled(false);
       return registration;
   }

}
