package com.studentfinancetracker.systemService.Controller.Private;

import com.studentfinancetracker.systemService.DataToObject.SystemEventDataToObject;
import com.studentfinancetracker.systemService.DataToObject.Request.Private.RecordEventRequest;
import com.studentfinancetracker.systemService.DataToObject.Respond.Private.InternalEventResponse;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Service-to-service API of the audit log, reachable only on the internal port with a valid service
 * token.
 *
 * Endpoints:
 *   - POST /internal/events: record an event. Called by authenticationService and adminService.
 *   - GET /internal/events: the newest 200 events. Called by adminService for GET /admin/events.
 *
 * Used by: authenticationService, adminService (over REST).
 * Uses: SystemEventDataToObject.
 */
@RestController
@RequestMapping("/internal/events")
public class InternalEventController {

   private final SystemEventDataToObject systemEventDataToObject;

   public InternalEventController(SystemEventDataToObject systemEventDataToObject) {
       this.systemEventDataToObject = systemEventDataToObject;
   }

   @PostMapping
   public ResponseEntity<InternalEventResponse> record(@Valid @RequestBody RecordEventRequest request) {
       return ResponseEntity.ok(systemEventDataToObject.record(request));
   }

   @GetMapping
   public ResponseEntity<List<InternalEventResponse>> list() {
       return ResponseEntity.ok(systemEventDataToObject.listRecent());
   }

}
