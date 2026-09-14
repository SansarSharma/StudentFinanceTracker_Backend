package com.studentfinancetracker.adminService.Client.Event;

import java.util.List;

/**
 * What adminService needs from systemService's audit log: record an event, and read the recent
 * events. Recording is best-effort and never fails the caller; reading does report failures,
 * because an admin looking at the feed should see that it is unavailable.
 *
 * Used by: AdminService. Implemented by EventRestClient.
 */
public interface EventClient {

   void record(String eventType, Long actorUserId, String actorUsername, String message);

   List<EventData> listRecent();
}
