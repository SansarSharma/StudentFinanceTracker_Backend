package com.studentfinancetracker.transactionService.Model;

import com.studentfinancetracker.transactionService.Enums.TransactionCategory;
import com.studentfinancetracker.transactionService.Enums.TransactionType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * JPA entity for the transactions table: one financial entry inside a worksheet.
 *
 * Rules:
 *   - worksheetId and userId are fixed at creation and have no setters. userId is a copy of the
 *     worksheet's owner, kept on the row so ownership can be checked without another service. A
 *     composite foreign key in the database guarantees the copy always matches the worksheet's real
 *     owner.
 *   - Category, type, amount, date and description can be changed by an update.
 *   - The amount is a non-negative magnitude stored as DECIMAL(12,2); the type gives it direction.
 *   - Deleting a worksheet deletes its transactions (ON DELETE CASCADE).
 *   - The protected no-argument constructor exists only for JPA.
 *
 * Used by: TransactionService, TransactionRepository, TransactionResponse,
 *          InternalTransactionResponse.
 * Uses: TransactionCategory, TransactionType.
 */
@Entity
@Table(name = "transactions")
public class Transaction {

   @Id
   @GeneratedValue(strategy = GenerationType.IDENTITY)
   private Long id;

   @Column(name = "worksheet_id", nullable = false)
   private Long worksheetId;

   @Column(name = "user_id", nullable = false)
   private Long userId;

   @Enumerated(EnumType.STRING)
   @Column(name = "category", nullable = false, length = 20)
   private TransactionCategory category;

   @Enumerated(EnumType.STRING)
   @Column(name = "type", nullable = false, length = 20)
   private TransactionType type;

   @Column(name = "amount", nullable = false, precision = 12, scale = 2)
   private BigDecimal amount;

   @Column(name = "transaction_date", nullable = false)
   private LocalDate transactionDate;

   @Column(name = "description", length = 255)
   private String description;

   @CreationTimestamp
   @Column(name = "created_at", nullable = false, updatable = false)
   private LocalDateTime createdAt;

   @UpdateTimestamp
   @Column(name = "updated_at", nullable = false)
   private LocalDateTime updatedAt;

   protected Transaction() {
   }

   public Transaction(Long worksheetId, Long userId, TransactionCategory category, TransactionType type,
                      BigDecimal amount, LocalDate transactionDate, String description) {
       this.worksheetId = worksheetId;
       this.userId = userId;
       this.category = category;
       this.type = type;
       this.amount = amount;
       this.transactionDate = transactionDate;
       this.description = description;
   }

   public Long getId() {
       return id;
   }

   public Long getWorksheetId() {
       return worksheetId;
   }

   public Long getUserId() {
       return userId;
   }

   public TransactionCategory getCategory() {
       return category;
   }

   public void setCategory(TransactionCategory category) {
       this.category = category;
   }

   public TransactionType getType() {
       return type;
   }

   public void setType(TransactionType type) {
       this.type = type;
   }

   public BigDecimal getAmount() {
       return amount;
   }

   public void setAmount(BigDecimal amount) {
       this.amount = amount;
   }

   public LocalDate getTransactionDate() {
       return transactionDate;
   }

   public void setTransactionDate(LocalDate transactionDate) {
       this.transactionDate = transactionDate;
   }

   public String getDescription() {
       return description;
   }

   public void setDescription(String description) {
       this.description = description;
   }

   public LocalDateTime getCreatedAt() {
       return createdAt;
   }

   public LocalDateTime getUpdatedAt() {
       return updatedAt;
   }
}
