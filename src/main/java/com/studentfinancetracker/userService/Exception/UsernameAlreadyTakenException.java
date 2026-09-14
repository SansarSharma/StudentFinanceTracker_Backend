package com.studentfinancetracker.userService.Exception;

/**
 * Registration was attempted with a username that already exists.
 *
 * Used by: UserService (thrown), UserExceptionHandler (mapped to 400).
 */
public class UsernameAlreadyTakenException extends RuntimeException {

   public UsernameAlreadyTakenException(String username) {
       super("Username already taken: " + username);
   }

}
