package com.studentfinancetracker.worksheetService.Enums;

/**
 * Lifecycle of a worksheet. Mirrors the chk_worksheets_status database constraint.
 *
 * Values:
 *   - DRAFT: the default at creation.
 *   - SAVED: set when the worksheet is saved through csvService. Saving is a point-in-time
 *     snapshot; the worksheet stays editable afterwards.
 *
 * Used by: Worksheet, WorksheetResponse.
 */
public enum WorksheetStatus {
    DRAFT,
    SAVED
}
