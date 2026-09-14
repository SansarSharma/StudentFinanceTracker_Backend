package com.studentfinancetracker.adminService.DataToObject.Respond.Public;

import com.studentfinancetracker.adminService.Client.Event.EventData;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * JSON shape of one audit event in the admin panel. It carries the event's fields plus line, a
 * ready-made one-line summary such as: [2026-09-30 5:39 PM EDT] userId=3 username=bad — account
 * banned by admin (adminId=1)
 *
 * Flow:
 *   1. Format the time as text in the America/New_York zone. The US locale is fixed so the text
 *      does not change with the locale of the machine the server runs on.
 *   2. Derive actorType from the event type: types starting with ADMIN_ are ADMIN, types starting
 *      with USER_ or LOGIN_ are USER, anything else is SYSTEM. A user who registered the name
 *      'admin' is therefore still shown as USER.
 *   3. Build the line. The username in it is chosen by a user, so control characters are replaced
 *      by spaces (it cannot forge a second line) and HTML special characters are escaped (it cannot
 *      inject markup).
 *
 * Used by: AdminController, AdminDataToObject.
 * Uses: EventData.
 *
 * Notes:
 *   - The separate actorUsername field is returned as stored; a client must render it as plain
 *     text.
 *   - The ampersand is escaped before the other HTML characters; otherwise the entities added for
 *     them would be escaped a second time.
 */
public record EventView(
       String occurredAt,
       String eventType,
       String actorType,
       Long actorUserId,
       String actorUsername,
       String message,
       String line
) {

   private static final DateTimeFormatter FORMATTER =
           DateTimeFormatter.ofPattern("yyyy-MM-dd h:mm a z", Locale.US).withZone(ZoneId.of("America/New_York"));

   public static EventView from(EventData event) {
       String timestamp = FORMATTER.format(event.occurredAt());
       String actorType = actorTypeFor(event.eventType());
       String safeUsername = sanitize(event.actorUsername());

       String actor = event.actorUserId() != null
               ? "userId=" + event.actorUserId() + " username=" + safeUsername
               : "username=" + safeUsername;
       String line = "[" + timestamp + "] " + actor + " \u2014 " + event.message();

       return new EventView(timestamp, event.eventType(), actorType, event.actorUserId(),
               event.actorUsername(), event.message(), line);
   }

   private static String actorTypeFor(String eventType) {
       if (eventType == null) {
           return "SYSTEM";
       }
       if (eventType.startsWith("ADMIN_")) {
           return "ADMIN";
       }
       if (eventType.startsWith("USER_") || eventType.startsWith("LOGIN_")) {
           return "USER";
       }
       return "SYSTEM";
   }

   private static String sanitize(String value) {
       if (value == null) {
           return "-";
       }
       String stripped = value.replaceAll("\\p{Cntrl}", " ");
       return stripped.replace("&", "&amp;")
               .replace("<", "&lt;")
               .replace(">", "&gt;")
               .replace("\"", "&quot;")
               .replace("'", "&#39;");
   }

}
