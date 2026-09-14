package com.studentfinancetracker.worksheetService.DataToObject.Request.Private;

import com.studentfinancetracker.worksheetService.Enums.WorksheetSource;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request body of POST /internal/worksheets. Unlike the public request it carries the owner's user
 * id and the source, because the caller is a trusted service acting for a user (csvService creating
 * a CSV_UPLOAD worksheet).
 *
 * Used by: InternalWorksheetController, WorksheetDataToObject.
 */
public record InternalWorksheetRequest(

       @NotNull
       Long userId,

       @NotBlank
       @Size(max = 100)
       String name,

       @NotNull
       WorksheetSource source
) {
}
