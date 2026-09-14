package com.studentfinancetracker.worksheetService.Model;

import com.studentfinancetracker.worksheetService.Enums.WorksheetSource;
import com.studentfinancetracker.worksheetService.Enums.WorksheetStatus;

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

import java.time.LocalDateTime;

/**
 * JPA entity for the worksheets table: a named container of transactions owned by one user. The
 * owner is stored as a plain user id, not as a relation to the User entity, so this module has no
 * compile-time dependency on userService; the foreign key to users lives in the database migration
 * only.
 *
 * Rules:
 *   - Owner and source are fixed at creation; only the name can be changed.
 *   - Status starts as DRAFT and moves to SAVED through markSaved().
 *   - The protected no-argument constructor exists only for JPA.
 *
 * Used by: WorksheetService, WorksheetRepository, WorksheetResponse.
 * Uses: WorksheetStatus, WorksheetSource.
 */
@Entity
@Table(name = "worksheets")
public class Worksheet {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private WorksheetStatus status = WorksheetStatus.DRAFT;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 20)
    private WorksheetSource source;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected Worksheet() {
    }

    public Worksheet(Long userId, String name, WorksheetSource source) {
        this.userId = userId;
        this.name = name;
        this.source = source;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public WorksheetStatus getStatus() {
        return status;
    }

    public void markSaved() {
        this.status = WorksheetStatus.SAVED;
    }

    public WorksheetSource getSource() {
        return source;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
