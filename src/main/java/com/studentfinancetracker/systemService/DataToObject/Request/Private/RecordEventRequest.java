package com.studentfinancetracker.systemService.DataToObject.Request.Private;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body of POST /internal/events. The length limits equal the column widths of the
 * system_events table, so an oversized value is refused with a 400 instead of failing at insert.
 *
 * Used by: InternalEventController, SystemEventDataToObject. Sent by authenticationService and
 *          adminService.
 */
public record RecordEventRequest(

       @NotBlank
       @Size(max = 50)
       String eventType,

       Long actorUserId,

       @Size(max = 50)
       String actorUsername,

       @NotBlank
       @Size(max = 500)
       String message
) {
}
