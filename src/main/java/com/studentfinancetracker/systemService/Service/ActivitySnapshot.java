package com.studentfinancetracker.systemService.Service;

import java.util.List;
import java.util.Map;

/**
 * A read-out of the activity counters at one moment: total requests, requests per endpoint,
 * requests per status class and the recent errors.
 *
 * Used by: ActivityCollector (built), adminService's ActivityView.
 * Uses: ActivityError.
 */
public record ActivitySnapshot(
       long totalRequests,
       Map<String, Long> byEndpoint,
       Map<String, Long> byStatusClass,
       List<ActivityError> recentErrors
) {
}
