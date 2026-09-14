package com.studentfinancetracker.chartService.Client.Worksheet;

/**
 * The part of worksheetService's worksheet JSON that chartService reads: the id and the owner. This
 * is the module's own record; modules share no types.
 *
 * Used by: WorksheetRestClient.
 */
public record WorksheetData(Long id, Long userId) {
}
