package com.studentfinancetracker.adminService.DataToObject.Request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body of POST /admin/password: the admin's current password and the new one, which must be
 * 8 to 72 characters.
 *
 * Used by: AdminController, AdminDataToObject.
 */
public record ChangePasswordRequest(

       @NotBlank
       String currentPassword,

       @NotBlank
       @Size(min = 8, max = 72)
       String newPassword
) {
}
