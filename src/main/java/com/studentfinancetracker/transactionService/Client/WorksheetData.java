package com.studentfinancetracker.transactionService.Client;

/**
 * The part of worksheetService's worksheet JSON that transactionService reads: the id and the
 * owner. This is the module's own record; modules share no types and unknown JSON fields are
 * ignored.
 *
 * Used by: WorksheetRestClient.
 */
public record WorksheetData(Long id, Long userId) {
}
