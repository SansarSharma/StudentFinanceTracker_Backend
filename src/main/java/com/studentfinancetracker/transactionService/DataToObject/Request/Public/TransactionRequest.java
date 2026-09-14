package com.studentfinancetracker.transactionService.DataToObject.Request.Public;

import com.studentfinancetracker.transactionService.Enums.TransactionCategory;
import com.studentfinancetracker.transactionService.Enums.TransactionType;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Request body of POST /transactions. The amount is a non-negative magnitude with at most 10
 * integer digits and 2 decimals; the type says whether it is an expense, a gain or net-zero.
 * transactionDate is the day the money moved, which is what analytics groups by.
 *
 * Used by: TransactionController, TransactionDataToObject.
 * Uses: TransactionCategory, TransactionType.
 */
public record TransactionRequest(

       @NotNull
       Long worksheetId,

       @NotNull
       TransactionCategory category,

       @NotNull
       TransactionType type,

       @NotNull
       @DecimalMin(value = "0.00")
       @Digits(integer = 10, fraction = 2)
       BigDecimal amount,

       @NotNull
       LocalDate transactionDate,

       @Size(max = 255)
       String description
) {
}
