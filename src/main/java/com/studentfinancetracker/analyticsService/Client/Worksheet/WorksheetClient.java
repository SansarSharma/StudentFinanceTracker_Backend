package com.studentfinancetracker.analyticsService.Client.Worksheet;

/**
 * The one question analyticsService asks worksheetService: who owns this worksheet? Answers the
 * owner's user id, or null when the worksheet does not exist.
 *
 * Used by: AnalyticsService. Implemented by WorksheetRestClient.
 */
public interface WorksheetClient {

   Long ownerOf(Long worksheetId);
}
