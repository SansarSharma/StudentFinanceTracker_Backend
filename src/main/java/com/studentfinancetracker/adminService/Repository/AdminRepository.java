package com.studentfinancetracker.adminService.Repository;

import com.studentfinancetracker.adminService.Model.Admin;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Database access for administrators. Lookups by username are served by the unique index on that
 * column.
 *
 * Used by: AdminService, AdminBootstrapRunner, UsernameCollisionCheck.
 * Uses: Admin.
 */
public interface AdminRepository extends JpaRepository<Admin, Long> {

   Optional<Admin> findByUsername(String username);

   boolean existsByUsername(String username);
}
