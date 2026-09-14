package com.studentfinancetracker.systemService.Service;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.LongAdder;

/**
 * Application-wide request counters for the admin panel, held in memory only. No database row is
 * written per request, and the counters start from zero after a restart.
 *
 * Flow:
 *   1. record: called once per handled request with the HTTP method, the matched path pattern and
 *      the response status. It increments the total, the counter of that endpoint and the counter
 *      of the status class (2xx, 4xx, ...). A status of 400 or above is also added to the list of
 *      recent errors, which keeps the newest 20.
 *   2. snapshot: returns a copy of all counters and the recent errors.
 *
 * Used by: ActivityInterceptor (writes) and adminService's AdminDataToObject (reads, for GET
 *          /admin/activity). This is the one place where a module calls another module's Java class
 *          directly instead of going over REST.
 * Uses: ActivityError, ActivitySnapshot.
 *
 * Notes:
 *   - Safe for concurrent requests: counters are LongAdders in concurrent maps.
 *   - Only the method, the path pattern (for example /worksheets/{id}) and the status are kept.
 *     Ids, query values, bodies and credentials never enter the collector.
 */
@Service
public class ActivityCollector {

   private static final int MAX_ERRORS = 20;

   private final LongAdder total = new LongAdder();
   private final Map<String, LongAdder> byEndpoint = new ConcurrentHashMap<>();
   private final Map<String, LongAdder> byStatusClass = new ConcurrentHashMap<>();
   private final Deque<ActivityError> recentErrors = new ConcurrentLinkedDeque<>();

   public void record(String method, String pathTemplate, int status) {
       total.increment();
       byEndpoint.computeIfAbsent(method + " " + pathTemplate, k -> new LongAdder()).increment();
       byStatusClass.computeIfAbsent((status / 100) + "xx", k -> new LongAdder()).increment();
       if (status >= 400) {
           recentErrors.addFirst(new ActivityError(Instant.now().toString(), method, pathTemplate, status));
           while (recentErrors.size() > MAX_ERRORS) {
               recentErrors.pollLast();
           }
       }
   }

   public ActivitySnapshot snapshot() {
       Map<String, Long> endpoints = new TreeMap<>();
       byEndpoint.forEach((key, adder) -> endpoints.put(key, adder.sum()));
       Map<String, Long> statuses = new TreeMap<>();
       byStatusClass.forEach((key, adder) -> statuses.put(key, adder.sum()));
       return new ActivitySnapshot(total.sum(), endpoints, statuses, new ArrayList<>(recentErrors));
   }

}
