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
 * Request body of PUT /transactions/{id}. It has the same fields as a create except the worksheet
 * id, because a transaction cannot be moved to another worksheet.
 *
 * Used by: TransactionController, TransactionDataToObject.
 * Uses: TransactionCategory, TransactionType.
 */
public record TransactionUpdateRequest(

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
