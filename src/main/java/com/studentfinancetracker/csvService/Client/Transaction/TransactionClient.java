package com.studentfinancetracker.csvService.Client.Transaction;

import java.util.List;

/**
 * What csvService needs to read from transactionService: every transaction of a worksheet, for an
 * export.
 *
 * Used by: CsvService. Implemented by TransactionRestClient.
 */
public interface TransactionClient {

   List<TransactionData> fetchByWorksheet(Long worksheetId);

}
