package com.studentfinancetracker.userService.Model;

import com.studentfinancetracker.userService.Enums.AccountState;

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
 * JPA entity for the users table: a student account. Administrators are a separate entity in
 * adminService with their own table; a user is never an admin.
 *
 * Rules:
 *   - The username is stored trimmed and lowercased and is unique.
 *   - Only the password hash is stored, never the password.
 *   - A new account is ACTIVE. After creation only the account state changes, except when the
 *     account is deleted: markDeleted then also replaces the username with the tombstone name and
 *     the password hash with a hash nobody knows the password of.
 *   - The protected no-argument constructor exists only for JPA.
 *
 * Used by: UserService, UserRepository, UsernameCollisionCheck, UserResponse, InternalUserResponse.
 * Uses: AccountState.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "username", nullable = false, unique = true, length = 50)
    private String username;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_state", nullable = false, length = 20)
    private AccountState accountState = AccountState.ACTIVE;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected User() {
    }

    public User(String username, String passwordHash) {
        this.username = username;
        this.passwordHash = passwordHash;
    }

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public AccountState getAccountState() {
        return accountState;
    }

    public void setAccountState(AccountState accountState) {
        this.accountState = accountState;
    }

    public void markDeleted(String tombstoneUsername, String replacementHash) {
        this.accountState = AccountState.DELETED;
        this.username = tombstoneUsername;
        this.passwordHash = replacementHash;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

}
