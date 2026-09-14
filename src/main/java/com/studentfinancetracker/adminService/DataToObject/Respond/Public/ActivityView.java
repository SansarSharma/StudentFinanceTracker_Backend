package com.studentfinancetracker.adminService.DataToObject.Respond.Public;

import com.studentfinancetracker.systemService.Service.ActivitySnapshot;

import java.util.List;
import java.util.Map;

/**
 * JSON shape of GET /admin/activity: total requests, requests per endpoint, requests per status
 * class and the recent errors. It copies systemService's in-memory snapshot into this module's own
 * record.
 *
 * Used by: AdminController, AdminDataToObject.
 * Uses: systemService's ActivitySnapshot, ActivityErrorView.
 */
public record ActivityView(
       long totalRequests,
       Map<String, Long> byEndpoint,
       Map<String, Long> byStatusClass,
       List<ActivityErrorView> recentErrors
) {
   public static ActivityView from(ActivitySnapshot snapshot) {
       List<ActivityErrorView> errors = snapshot.recentErrors().stream()
               .map(ActivityErrorView::from)
               .toList();
       return new ActivityView(snapshot.totalRequests(), snapshot.byEndpoint(), snapshot.byStatusClass(), errors);
   }
}
