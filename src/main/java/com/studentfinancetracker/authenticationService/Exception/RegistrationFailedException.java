package com.studentfinancetracker.authenticationService.Exception;

/**
 * A registration was refused, either by userService (name taken, invalid name) or because the
 * password exceeds 72 bytes. The message says why.
 *
 * Used by: UserRestClient, AuthController (thrown), AuthExceptionHandler (mapped to 400).
 */
public class RegistrationFailedException extends RuntimeException {

   public RegistrationFailedException(String message) {
       super(message);
   }

}
