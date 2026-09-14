package com.studentfinancetracker.adminService.Exception;

/**
 * A deletion would have removed the only remaining admin.
 *
 * Used by: AdminService (thrown), AdminExceptionHandler (mapped to 409).
 */
public class LastAdminException extends RuntimeException {

   public LastAdminException() {
       super("Cannot delete the last remaining admin");
   }
}
