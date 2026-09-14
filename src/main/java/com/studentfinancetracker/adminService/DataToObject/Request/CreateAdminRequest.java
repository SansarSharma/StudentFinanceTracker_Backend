package com.studentfinancetracker.adminService.DataToObject.Request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body of POST /admin/admins: the new admin's username (at most 50 characters) and password
 * (8 to 72 characters). The minimum matches the bootstrap admin and POST /admin/password, so every
 * admin password set through the API meets the same rule. The 72-byte BCrypt limit is checked by
 * AdminService.
 *
 * Used by: AdminController, AdminDataToObject.
 */
public record CreateAdminRequest(

        @NotBlank
        @Size(max = 50)
        String username,

        @NotBlank
        @Size(min = 8, max = 72)
        String password
) {
}