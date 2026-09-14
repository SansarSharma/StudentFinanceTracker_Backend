package com.studentfinancetracker.userService.Exception;

/**
 * A credential check failed. Unknown username and wrong password deliberately raise the same error,
 * so a caller cannot find out which usernames exist. The password check before an account deletion
 * raises it too when the password does not match.
 *
 * Used by: UserService (thrown), UserExceptionHandler (mapped to 401).
 */
public class InvalidCredentialsException extends RuntimeException {

   public InvalidCredentialsException() {
       super("Invalid username or password");
   }

}
