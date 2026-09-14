package com.studentfinancetracker.analyticsService.Client.Worksheet;

/**
 * The part of worksheetService's worksheet JSON that analyticsService reads: the id and the owner.
 * This is the module's own record; modules share no types.
 *
 * Used by: WorksheetRestClient.
 */
public record WorksheetData(Long id, Long userId) {
}
