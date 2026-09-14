package com.studentfinancetracker.transactionService.DataToObject.Request.Private;

import com.studentfinancetracker.transactionService.Enums.TransactionCategory;
import com.studentfinancetracker.transactionService.Enums.TransactionType;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Request body of POST /internal/transactions. Unlike the public request it carries the owner's
 * user id: the calling service supplies it, so the row can be saved without looking the worksheet
 * up again.
 *
 * Used by: InternalTransactionController, TransactionDataToObject. Sent by csvService.
 * Uses: TransactionCategory, TransactionType.
 */
public record InternalTransactionRequest(
       @NotNull Long worksheetId,
       @NotNull Long userId,
       @NotNull TransactionCategory category,
       @NotNull TransactionType type,
       @NotNull @DecimalMin(value = "0.00") @Digits(integer = 10, fraction = 2) BigDecimal amount,
       @NotNull LocalDate transactionDate,
       @Size(max = 255) String description
) {
}
