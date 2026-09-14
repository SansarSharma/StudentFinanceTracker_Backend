package com.studentfinancetracker.adminService.DataToObject.Respond.Private;

import com.studentfinancetracker.adminService.Model.Admin;

/**
 * JSON answer of a successful admin credential check on the internal API: the admin's id and
 * username, never the password hash.
 *
 * Used by: InternalAdminController, AdminDataToObject. authenticationService reads it into its own
 *          AdminData record.
 * Uses: Admin.
 */
public record InternalAdminResponse(
       Long adminId,
       String username
) {
   public static InternalAdminResponse from(Admin admin) {
       return new InternalAdminResponse(admin.getId(), admin.getUsername());
   }
}
