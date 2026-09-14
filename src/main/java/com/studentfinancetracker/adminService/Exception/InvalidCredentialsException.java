package com.studentfinancetracker.adminService.Exception;

/**
 * An admin credential check failed. Unknown username and wrong password deliberately raise the same
 * error, so a caller cannot find out which admin usernames exist.
 *
 * Used by: AdminService (thrown), AdminExceptionHandler (mapped to 401).
 */
public class InvalidCredentialsException extends RuntimeException {

   public InvalidCredentialsException() {
       super("Invalid username or password");
   }
}
