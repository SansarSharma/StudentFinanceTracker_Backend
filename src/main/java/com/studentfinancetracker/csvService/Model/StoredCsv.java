package com.studentfinancetracker.csvService.Model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * JPA entity for the stored_csvs table: a snapshot of a worksheet's CSV export, taken when the user
 * saves the worksheet. Rows are only ever inserted.
 *
 * Rules:
 *   - worksheet_id and user_id are plain ids without a database foreign key, because csvService
 *     reaches worksheets over REST. A snapshot therefore outlives its worksheet.
 *   - schema_version records the layout of the CSV, so older snapshots stay readable if the format
 *     changes.
 *   - The protected no-argument constructor exists only for JPA.
 *
 * Used by: CsvSaveService, StoredCsvRepository.
 */
@Entity
@Table(name = "stored_csvs")
public class StoredCsv {

   @Id
   @GeneratedValue(strategy = GenerationType.IDENTITY)
   private Long id;

   @Column(name = "worksheet_id", nullable = false)
   private Long worksheetId;

   @Column(name = "user_id", nullable = false)
   private Long userId;

   @Column(name = "filename", nullable = false, length = 255)
   private String filename;

   @Column(name = "content", nullable = false, columnDefinition = "TEXT")
   private String content;

   @Column(name = "schema_version", nullable = false)
   private int schemaVersion;

   @CreationTimestamp
   @Column(name = "created_at", nullable = false, updatable = false)
   private LocalDateTime createdAt;

   protected StoredCsv() {
   }

   public StoredCsv(Long worksheetId, Long userId, String filename, String content, int schemaVersion) {
       this.worksheetId = worksheetId;
       this.userId = userId;
       this.filename = filename;
       this.content = content;
       this.schemaVersion = schemaVersion;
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

   public String getFilename() {
       return filename;
   }

   public String getContent() {
       return content;
   }

   public int getSchemaVersion() {
       return schemaVersion;
   }

   public LocalDateTime getCreatedAt() {
       return createdAt;
   }

}
