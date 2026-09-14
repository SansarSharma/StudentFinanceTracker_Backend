package com.studentfinancetracker.adminService.Client.Event;

import java.time.Instant;

/**
 * adminService's own record for an audit event as returned by systemService.
 *
 * Used by: EventRestClient, AdminService, EventView.
 */
public record EventData(
       Instant occurredAt,
       String eventType,
       Long actorUserId,
       String actorUsername,
       String message
) {
}
