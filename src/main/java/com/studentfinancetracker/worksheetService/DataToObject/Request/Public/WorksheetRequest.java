package com.studentfinancetracker.worksheetService.DataToObject.Request.Public;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body of POST /worksheets. It holds only the name: the owner is the authenticated caller,
 * so a client cannot create a worksheet for someone else.
 *
 * Used by: WorksheetController, WorksheetDataToObject.
 */
public record WorksheetRequest(

       @NotBlank
       @Size(max = 100)
       String name
) {
}
