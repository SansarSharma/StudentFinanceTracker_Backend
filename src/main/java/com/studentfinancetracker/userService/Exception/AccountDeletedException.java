package com.studentfinancetracker.userService.Exception;

/**
 * A state change was asked for an account that has been deleted. A deleted account is a tombstone
 * and its state can never change again.
 *
 * Used by: UserService (thrown), UserExceptionHandler (mapped to 409).
 */
public class AccountDeletedException extends RuntimeException {

   public AccountDeletedException() {
       super("Account is deleted");
   }

}
