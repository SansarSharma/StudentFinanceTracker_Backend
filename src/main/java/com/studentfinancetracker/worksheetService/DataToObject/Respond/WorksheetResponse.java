package com.studentfinancetracker.worksheetService.DataToObject.Respond;

import com.studentfinancetracker.worksheetService.Enums.WorksheetSource;
import com.studentfinancetracker.worksheetService.Enums.WorksheetStatus;
import com.studentfinancetracker.worksheetService.Model.Worksheet;

import java.time.LocalDateTime;

/**
 * JSON shape of a worksheet, returned by both the public and the internal API. It builds itself
 * from the entity with from(Worksheet), so no separate mapper class is needed.
 *
 * Used by: WorksheetController, InternalWorksheetController, WorksheetDataToObject. Other services
 *          read the fields they need from this JSON into their own WorksheetData records.
 * Uses: Worksheet.
 */
public record WorksheetResponse(
       Long id,
       Long userId,
       String name,
       WorksheetStatus status,
       WorksheetSource source,
       LocalDateTime createdAt,
       LocalDateTime updatedAt
) {
   public static WorksheetResponse from(Worksheet worksheet) {
       return new WorksheetResponse(
               worksheet.getId(),
               worksheet.getUserId(),
               worksheet.getName(),
               worksheet.getStatus(),
               worksheet.getSource(),
               worksheet.getCreatedAt(),
               worksheet.getUpdatedAt()
       );
   }
}
