package com.studentfinancetracker.systemService.Config;

import com.studentfinancetracker.systemService.Service.ActivityCollector;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

/**
 * Feeds the ActivityCollector. After each request handled by Spring MVC it records the HTTP method,
 * the matched path pattern and the response status.
 *
 * Used by: Spring MVC; registered by WebConfig.
 * Uses: ActivityCollector.
 *
 * Notes:
 *   - The path pattern is recorded (/worksheets/{id}), never the real URL, so ids do not end up in
 *     the monitor. A request that matched no route is recorded as '(unmatched)' for the same
 *     reason, and to keep the number of distinct keys bounded.
 *   - Requests rejected by the security filters (401, 403) never reach Spring MVC and are not
 *     counted.
 */
@Component
public class ActivityInterceptor implements HandlerInterceptor {

   private static final String UNMATCHED = "(unmatched)";

   private final ActivityCollector collector;

   public ActivityInterceptor(ActivityCollector collector) {
       this.collector = collector;
   }

   @Override
   public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
       Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
       String path = pattern != null ? pattern.toString() : UNMATCHED;
       collector.record(request.getMethod(), path, response.getStatus());
   }

}
