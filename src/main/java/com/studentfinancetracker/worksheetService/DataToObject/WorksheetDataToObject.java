package com.studentfinancetracker.worksheetService.DataToObject;

import com.studentfinancetracker.worksheetService.DataToObject.Request.Private.InternalWorksheetRequest;
import com.studentfinancetracker.worksheetService.DataToObject.Request.Public.WorksheetRenameRequest;
import com.studentfinancetracker.worksheetService.DataToObject.Request.Public.WorksheetRequest;
import com.studentfinancetracker.worksheetService.DataToObject.Respond.WorksheetPurgeResponse;
import com.studentfinancetracker.worksheetService.DataToObject.Respond.WorksheetResponse;
import com.studentfinancetracker.worksheetService.Model.Worksheet;
import com.studentfinancetracker.worksheetService.Service.WorksheetService;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Sits between the worksheet controllers and WorksheetService: unpacks request records, calls the
 * service and converts the resulting entity into a WorksheetResponse (or, for a purge, the number
 * of worksheets deleted into a WorksheetPurgeResponse). Public methods pass on the caller id taken
 * from the token so the service can enforce ownership; internal methods do not, because callers of
 * the internal API are trusted services.
 *
 * Used by: WorksheetController, InternalWorksheetController.
 * Uses: WorksheetService, WorksheetResponse, WorksheetPurgeResponse.
 */
@Component
public class WorksheetDataToObject {

   private final WorksheetService worksheetService;

   public WorksheetDataToObject(WorksheetService worksheetService) {
       this.worksheetService = worksheetService;
   }

   public WorksheetResponse create(Long userId, WorksheetRequest request) {
       return WorksheetResponse.from(worksheetService.create(userId, request.name()));
   }

   public WorksheetResponse get(Long id, Long callerId) {
       return WorksheetResponse.from(worksheetService.getOwned(id, callerId));
   }

   public List<WorksheetResponse> listByUser(Long userId) {
       return worksheetService.listByUser(userId).stream()
               .map(WorksheetResponse::from)
               .toList();
   }

   public WorksheetResponse rename(Long id, WorksheetRenameRequest request, Long callerId) {
       return WorksheetResponse.from(worksheetService.rename(id, request.name(), callerId));
   }

   public void delete(Long id, Long callerId) {
       worksheetService.delete(id, callerId);
   }

   public WorksheetResponse getInternal(Long id) {
       return WorksheetResponse.from(worksheetService.getById(id));
   }

   public WorksheetResponse createInternal(InternalWorksheetRequest request) {
       Worksheet created = worksheetService.create(request.userId(), request.name(), request.source());
       return WorksheetResponse.from(created);
   }

   public WorksheetResponse markSaved(Long id) {
       return WorksheetResponse.from(worksheetService.markSaved(id));
   }

   public WorksheetPurgeResponse purgeByUser(Long userId) {
       return new WorksheetPurgeResponse(worksheetService.purgeByUser(userId));
   }

}
