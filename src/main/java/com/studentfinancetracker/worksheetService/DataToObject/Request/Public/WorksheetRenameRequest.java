package com.studentfinancetracker.worksheetService.DataToObject.Request.Public;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body of PUT /worksheets/{id}: the new name, capped at the column width (100).
 *
 * Used by: WorksheetController, WorksheetDataToObject.
 */
public record WorksheetRenameRequest(

       @NotBlank
       @Size(max = 100)
       String name
) {
}
