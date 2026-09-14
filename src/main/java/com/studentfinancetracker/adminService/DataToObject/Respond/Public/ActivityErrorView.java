package com.studentfinancetracker.adminService.DataToObject.Respond.Public;

import com.studentfinancetracker.systemService.Service.ActivityError;

/**
 * JSON shape of one recent failed request in the admin panel: time, method, path pattern and
 * status.
 *
 * Used by: ActivityView.
 * Uses: systemService's ActivityError.
 */
public record ActivityErrorView(
       String timestamp,
       String method,
       String path,
       int status
) {
   public static ActivityErrorView from(ActivityError error) {
       return new ActivityErrorView(error.timestamp(), error.method(), error.path(), error.status());
   }
}
