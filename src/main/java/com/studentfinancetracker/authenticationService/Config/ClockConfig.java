package com.studentfinancetracker.authenticationService.Config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Provides the application's Clock (UTC system time). Classes whose behaviour depends on time take
 * the clock as a constructor argument, so tests can pass a clock they control.
 *
 * Used by: TokenBucketRateLimiter, LoginFailureTracker, AccountStateCache, JwtService.
 */
@Configuration
public class ClockConfig {
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

}