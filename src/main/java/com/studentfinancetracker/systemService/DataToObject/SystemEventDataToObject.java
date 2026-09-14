package com.studentfinancetracker.systemService.DataToObject;

import com.studentfinancetracker.systemService.DataToObject.Request.Private.RecordEventRequest;
import com.studentfinancetracker.systemService.DataToObject.Respond.Private.InternalEventResponse;
import com.studentfinancetracker.systemService.Service.SystemEventService;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Sits between InternalEventController and SystemEventService: unpacks the request record, calls
 * the service and converts stored events into InternalEventResponse records.
 *
 * Used by: InternalEventController.
 * Uses: SystemEventService, InternalEventResponse.
 */
@Component
public class SystemEventDataToObject {

   private final SystemEventService systemEventService;

   public SystemEventDataToObject(SystemEventService systemEventService) {
       this.systemEventService = systemEventService;
   }

   public InternalEventResponse record(RecordEventRequest request) {
       return InternalEventResponse.from(systemEventService.record(
               request.eventType(), request.actorUserId(), request.actorUsername(), request.message()));
   }

   public List<InternalEventResponse> listRecent() {
       return systemEventService.listRecent().stream().map(InternalEventResponse::from).toList();
   }

}
