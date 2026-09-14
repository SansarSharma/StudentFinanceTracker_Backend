package com.studentfinancetracker.authenticationService.Exception;

import java.util.Locale;

/**
 * A login had the right password but the account is suspended or banned. The message names the
 * state ('Your account has been suspended.'), which is acceptable because only someone who knows
 * the password gets this far.
 *
 * Used by: AuthService (thrown), AuthExceptionHandler (mapped to 403).
 */
public class AccountNotActiveException extends RuntimeException {

    public AccountNotActiveException(String accountState) {
        super("Your account has been " + accountState.toLowerCase(Locale.ROOT) + ".");
    }

}
