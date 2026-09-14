package com.studentfinancetracker.userService.Exception;

/**
 * No user exists with the requested id.
 *
 * Used by: UserService (thrown), UserExceptionHandler (mapped to 404).
 */
public class UserNotFoundException extends RuntimeException {

   public UserNotFoundException(Long id) {
       super("User not found: " + id);
   }

}
