package com.studentfinancetracker.transactionService.Repository;

import com.studentfinancetracker.transactionService.Model.Transaction;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Database access for transactions. findByWorksheetIdOrderByTransactionDateAscIdAsc returns every
 * row of a worksheet and backs the internal API; findByWorksheetIdAndUserIdOrderByTransactionDateAscIdAsc
 * returns only the caller's rows and backs the public list. Both return the rows by transactionDate,
 * then id, so the order is decided here and not by the frontend, and a CSV export lists them by date.
 *
 * Used by: TransactionService.
 * Uses: Transaction.
 */
public interface TransactionRepository extends JpaRepository<Transaction, Long> {

   List<Transaction> findByWorksheetIdOrderByTransactionDateAscIdAsc(Long worksheetId);

   List<Transaction> findByWorksheetIdAndUserIdOrderByTransactionDateAscIdAsc(Long worksheetId, Long userId);

}