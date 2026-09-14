package com.studentfinancetracker.systemService.DataToObject.Respond.Private;

import com.studentfinancetracker.systemService.Model.SystemEvent;

import java.time.Instant;

/**
 * JSON shape of an audit event on the internal API.
 *
 * Used by: InternalEventController, SystemEventDataToObject. adminService reads it into its own
 *          EventData record and formats it for the admin panel.
 * Uses: SystemEvent.
 */
public record InternalEventResponse(
       Instant occurredAt,
       String eventType,
       Long actorUserId,
       String actorUsername,
       String message
) {
   public static InternalEventResponse from(SystemEvent event) {
       return new InternalEventResponse(
               event.getOccurredAt(), event.getEventType(),
               event.getActorUserId(), event.getActorUsername(), event.getMessage());
   }
}
