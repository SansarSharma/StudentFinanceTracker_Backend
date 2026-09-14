package com.studentfinancetracker.systemService.Config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Registers the ActivityInterceptor for all routes except the API documentation pages and
 * /internal/**. Service-to-service calls are left out so the admin panel's numbers describe the
 * public API only.
 *
 * Used by: Spring MVC, at startup.
 * Uses: ActivityInterceptor.
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

   private final ActivityInterceptor activityInterceptor;

   public WebConfig(ActivityInterceptor activityInterceptor) {
       this.activityInterceptor = activityInterceptor;
   }

   @Override
   public void addInterceptors(InterceptorRegistry registry) {
       registry.addInterceptor(activityInterceptor)
               .excludePathPatterns("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**", "/internal/**");
   }

}
