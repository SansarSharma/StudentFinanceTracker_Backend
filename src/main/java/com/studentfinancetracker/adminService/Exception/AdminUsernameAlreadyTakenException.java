package com.studentfinancetracker.adminService.Exception;

/**
 * An admin was to be created with a username that already exists.
 *
 * Used by: AdminService (thrown), AdminExceptionHandler (mapped to 400).
 */
public class AdminUsernameAlreadyTakenException extends RuntimeException {

   public AdminUsernameAlreadyTakenException(String username) {
       super("Admin username already taken: " + username);
   }
}
