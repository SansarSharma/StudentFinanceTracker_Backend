package com.studentfinancetracker.authenticationService.Exception;

/**
 * The password re-entered to confirm an account deletion is wrong. It answers 400, not 401: the
 * caller is signed in, and the frontend treats any 401 as a lost session and signs the user out.
 *
 * Used by: UserRestClient (thrown when userService answers 401 to the password check),
 *          AuthController (thrown for a password longer than 72 bytes, which can never be
 *          right), AuthExceptionHandler (mapped to 400).
 */
public class IncorrectPasswordException extends RuntimeException {

   public IncorrectPasswordException() {
       super("Password is incorrect");
   }

}
