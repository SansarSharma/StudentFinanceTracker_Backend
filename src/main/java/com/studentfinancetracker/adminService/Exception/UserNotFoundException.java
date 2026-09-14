package com.studentfinancetracker.adminService.Exception;

/**
 * An admin action referred to a user id that does not exist.
 *
 * Used by: UserRestClient (thrown when userService answers 404), AdminExceptionHandler (mapped to
 *          404).
 */
public class UserNotFoundException extends RuntimeException {

   public UserNotFoundException(Long id) {
       super("User not found: " + id);
   }
}
