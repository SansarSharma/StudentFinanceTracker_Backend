package com.studentfinancetracker.adminService.Exception;

/**
 * A password change supplied a wrong current password. It answers 400, not 401, on purpose: clients
 * treat 401 as an expired session, and a mistyped password must not log the admin out.
 *
 * Used by: AdminService (thrown), AdminExceptionHandler (mapped to 400).
 */
public class IncorrectCurrentPasswordException extends RuntimeException {

   public IncorrectCurrentPasswordException() {
       super("Current password is incorrect");
   }
}
