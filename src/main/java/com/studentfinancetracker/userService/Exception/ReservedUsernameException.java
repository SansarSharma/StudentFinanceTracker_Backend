package com.studentfinancetracker.userService.Exception;

/**
 * A username offered at registration passes the format rule but looks like it speaks for the app
 * or its staff (see ReservedUsernames).
 *
 * Used by: UserService (thrown), UserExceptionHandler (mapped to 400 with a field detail on
 *          username).
 */
public class ReservedUsernameException extends RuntimeException {

    public ReservedUsernameException() {
        super("That username is reserved.");
    }

}
