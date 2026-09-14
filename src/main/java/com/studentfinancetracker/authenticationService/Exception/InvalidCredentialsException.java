package com.studentfinancetracker.authenticationService.Exception;

/**
 * A login failed. Unknown username and wrong password deliberately produce the same error, so a
 * caller cannot find out which usernames exist.
 *
 * Used by: UserRestClient, AdminRestClient (thrown), AuthService (recorded and rethrown),
 *          AuthController (counted towards the account's cooldown and rethrown),
 *          AuthExceptionHandler (mapped to 401).
 */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException() {
        super("Invalid username or password");
    }

}