package com.studentfinancetracker.worksheetService.Enums;

/**
 * How a worksheet was started. The value is set by the creation path, never by client input, and
 * mirrors the chk_worksheets_source database constraint.
 *
 * Values:
 *   - FRESH: created empty through POST /worksheets.
 *   - LOADED: copied from an earlier worksheet (reserved, no endpoint creates it yet).
 *   - CSV_UPLOAD: created by a CSV import.
 *
 * Used by: Worksheet, WorksheetService, InternalWorksheetRequest, WorksheetResponse.
 */
public enum WorksheetSource {
   FRESH,
   LOADED,
   CSV_UPLOAD
}
