package com.studentfinancetracker.adminService.Exception;

/**
 * An admin username does not meet the format rule (3 to 30 characters of a-z, 0-9, underscore).
 *
 * Used by: AdminService (thrown), AdminExceptionHandler (mapped to 400).
 */
public class InvalidUsernameException extends RuntimeException {
    public InvalidUsernameException(String message) {
        super(message);
    }
}
