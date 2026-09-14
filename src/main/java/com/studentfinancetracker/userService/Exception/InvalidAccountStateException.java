package com.studentfinancetracker.userService.Exception;

/**
 * A state change asked for a state that cannot be set directly. DELETED is set only by the account
 * deletion flow, never through the state endpoint.
 *
 * Used by: UserService (thrown), UserExceptionHandler (mapped to 400).
 */
public class InvalidAccountStateException extends RuntimeException {

   public InvalidAccountStateException(String message) {
       super(message);
   }

}
