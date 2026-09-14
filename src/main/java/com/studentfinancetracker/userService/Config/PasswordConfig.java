package com.studentfinancetracker.userService.Config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Provides the application's PasswordEncoder: BCrypt, which is salted and deliberately slow. The
 * bean is defined here because userService is the authority for user credentials.
 *
 * Used by: UserService and adminService's AdminService (both hash and verify passwords with it).
 */
@Configuration
public class PasswordConfig {

   @Bean
   public PasswordEncoder passwordEncoder() {
       return new BCryptPasswordEncoder();
   }

}
