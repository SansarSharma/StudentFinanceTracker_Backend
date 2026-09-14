package com.studentfinancetracker.adminService.DataToObject.Respond.Public;

import com.studentfinancetracker.adminService.Model.Admin;

import java.time.LocalDateTime;

/**
 * JSON shape of an administrator in the admin panel: id, username and creation time, never the
 * password hash.
 *
 * Used by: AdminController, AdminDataToObject.
 * Uses: Admin.
 */
public record AdminView(
       Long adminId,
       String username,
       LocalDateTime createdAt
) {
   public static AdminView from(Admin admin) {
       return new AdminView(admin.getId(), admin.getUsername(), admin.getCreatedAt());
   }
}
