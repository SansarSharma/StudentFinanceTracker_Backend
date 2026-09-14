package com.studentfinancetracker.adminService.Model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * JPA entity for the admins table: an administrator account. It is a separate entity and table from
 * User, and adminService alone holds its password hash.
 *
 * Rules:
 *   - The username is stored trimmed and lowercased and is unique.
 *   - Only the password hash is stored. Replacing it (a password change) is the only possible
 *     modification.
 *   - The protected no-argument constructor exists only for JPA.
 *
 * Used by: AdminService, AdminRepository, UsernameCollisionCheck, AdminView, InternalAdminResponse.
 */
@Entity
@Table(name = "admins")
public class Admin {

   @Id
   @GeneratedValue(strategy = GenerationType.IDENTITY)
   private Long id;

   @Column(nullable = false, unique = true, length = 50)
   private String username;

   @Column(name = "password_hash", nullable = false, length = 255)
   private String passwordHash;

   @CreationTimestamp
   @Column(name = "created_at", nullable = false, updatable = false)
   private LocalDateTime createdAt;

   @UpdateTimestamp
   @Column(name = "updated_at", nullable = false)
   private LocalDateTime updatedAt;

   protected Admin() {
   }

   public Admin(String username, String passwordHash) {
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

   public void changePasswordHash(String newPasswordHash) {
       this.passwordHash = newPasswordHash;
   }

   public LocalDateTime getCreatedAt() {
       return createdAt;
   }
}
