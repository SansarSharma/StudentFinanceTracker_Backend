package com.studentfinancetracker.transactionService.Service;

import com.studentfinancetracker.transactionService.Client.WorksheetClient;
import com.studentfinancetracker.transactionService.Enums.TransactionCategory;
import com.studentfinancetracker.transactionService.Enums.TransactionType;
import com.studentfinancetracker.transactionService.Exception.TransactionNotFoundException;
import com.studentfinancetracker.transactionService.Exception.WorksheetAccessException;
import com.studentfinancetracker.transactionService.Exception.InvalidTransactionException;
import com.studentfinancetracker.transactionService.Model.Transaction;
import com.studentfinancetracker.transactionService.Repository.TransactionRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Business logic for transactions, the individual entries (an expense, a gain or a net-zero
 * movement) inside a worksheet. Each row stores its owner's user id next to its worksheet id, so
 * reads, updates and deletes are checked locally without calling worksheetService. A transaction
 * that is not the caller's is reported as not found (404).
 *
 * Flow:
 *   1. create (public): validate the date and the amount, ask worksheetService who owns the target
 *      worksheet, answer 404 unless that is the caller, then save the row with the caller as its
 *      owner.
 *   2. createInternal: validate the amount and save the row with the owner supplied by the calling
 *      service. Used by csvService during an import, for a worksheet it has just created for that
 *      user, so no worksheet lookup is needed.
 *   3. getOwned, update, delete: load the row, check that its stored owner is the caller, then act.
 *      A transaction can never move to another worksheet or change owner.
 *   4. listByWorksheet: the caller's rows in one worksheet. listByWorksheetInternal: every row of a
 *      worksheet, for analyticsService and csvService, which check ownership themselves. Both
 *      return the rows by transactionDate, then id.
 *
 * Used by: TransactionDataToObject, on behalf of TransactionController and
 *          InternalTransactionController.
 * Uses: TransactionRepository, WorksheetClient.
 *
 * Notes:
 *   - The public create is deliberately not transactional. Its ownership check is a REST call whose
 *     handler needs a database connection of its own; holding a connection across that call would
 *     let a handful of concurrent creates use up the whole connection pool. The single save runs in
 *     the repository's own transaction.
 *   - create and update accept dates from 2000-01-01 to 2100-12-31 only.
 *   - Amounts must fit the DECIMAL(12,2) column: at most 10 integer digits and 2 decimal places.
 *     This repeats the @Digits rule of the request records, because @Digits can be bypassed by an
 *     extreme exponent.
 */
@Service
public class TransactionService {

    private final TransactionRepository transactionRepository;
    private final WorksheetClient worksheetClient;
    private static final LocalDate MIN_DATE = LocalDate.of(2000, 1, 1);
    private static final LocalDate MAX_DATE = LocalDate.of(2100, 12, 31);
    private static final int MAX_INTEGER_DIGITS = 10;
    private static final int MAX_FRACTION_DIGITS = 2;

    public TransactionService(TransactionRepository transactionRepository, WorksheetClient worksheetClient) {
        this.transactionRepository = transactionRepository;
        this.worksheetClient = worksheetClient;
    }

    public Transaction create(Long worksheetId, TransactionCategory category, TransactionType type,
                              BigDecimal amount, LocalDate transactionDate, String description, Long callerId) {
        validateDate(transactionDate);
        validateAmount(amount);
        Long owner = worksheetClient.ownerOf(worksheetId);
        if (owner == null || !owner.equals(callerId)) {
            throw new WorksheetAccessException(worksheetId);
        }
        return transactionRepository.save(
                new Transaction(worksheetId, callerId, category, type, amount, transactionDate, description));
    }

    @Transactional
    public Transaction createInternal(Long worksheetId, Long userId, TransactionCategory category, TransactionType type,
                                      BigDecimal amount, LocalDate transactionDate, String description) {
        validateAmount(amount);
        return transactionRepository.save(
                new Transaction(worksheetId, userId, category, type, amount, transactionDate, description));
    }

    private Transaction getById(Long id) {
        return transactionRepository.findById(id)
                .orElseThrow(() -> new TransactionNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public Transaction getOwned(Long id, Long callerId) {
        Transaction transaction = getById(id);
        if (!transaction.getUserId().equals(callerId)) {
            throw new TransactionNotFoundException(id);
        }
        return transaction;
    }

    @Transactional(readOnly = true)
    public List<Transaction> listByWorksheet(Long worksheetId, Long callerId) {
        return transactionRepository.findByWorksheetIdAndUserIdOrderByTransactionDateAscIdAsc(worksheetId, callerId);
    }

    @Transactional(readOnly = true)
    public List<Transaction> listByWorksheetInternal(Long worksheetId) {
        return transactionRepository.findByWorksheetIdOrderByTransactionDateAscIdAsc(worksheetId);
    }

    @Transactional
    public Transaction update(Long id, TransactionCategory category, TransactionType type,
                              BigDecimal amount, LocalDate transactionDate, String description, Long callerId) {
        validateDate(transactionDate);
        validateAmount(amount);
        Transaction transaction = getOwned(id, callerId);
        transaction.setCategory(category);
        transaction.setType(type);
        transaction.setAmount(amount);
        transaction.setTransactionDate(transactionDate);
        transaction.setDescription(description);
        return transactionRepository.save(transaction);
    }

    @Transactional
    public void delete(Long id, Long callerId) {
        getOwned(id, callerId);
        transactionRepository.deleteById(id);
    }

    private void validateDate(LocalDate date) {
        if (date.isBefore(MIN_DATE) || date.isAfter(MAX_DATE)) {
            throw new InvalidTransactionException(
                    "transactionDate must be between " + MIN_DATE + " and " + MAX_DATE);
        }
    }

    private void validateAmount(BigDecimal amount) {
        // long, not int: precision() - scale() overflows int for an exponent near 2^31 (e.g. 1E+2147483647).
        long integerDigits = (long) amount.precision() - amount.scale();
        if (integerDigits > MAX_INTEGER_DIGITS || amount.scale() > MAX_FRACTION_DIGITS) {
            throw new InvalidTransactionException(
                    "amount must have at most " + MAX_INTEGER_DIGITS + " integer digits and "
                            + MAX_FRACTION_DIGITS + " decimal places");
        }
    }

}
