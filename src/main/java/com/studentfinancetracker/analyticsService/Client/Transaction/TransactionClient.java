package com.studentfinancetracker.analyticsService.Client.Transaction;

import java.util.List;

/**
 * What analyticsService needs from transactionService: every transaction of a worksheet.
 *
 * Used by: AnalyticsService. Implemented by TransactionRestClient.
 */
public interface TransactionClient {

   List<TransactionData> fetchByWorksheet(Long worksheetId);
}
