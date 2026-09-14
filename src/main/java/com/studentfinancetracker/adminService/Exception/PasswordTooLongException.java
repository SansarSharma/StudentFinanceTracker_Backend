package com.studentfinancetracker.adminService.Exception;

/**
 * A password is longer than 72 bytes, BCrypt's limit. The limit is in bytes, so a password of fewer
 * than 72 characters can exceed it when it contains multi-byte characters.
 *
 * Used by: AdminService (thrown), AdminExceptionHandler (mapped to 400).
 */
public class PasswordTooLongException extends RuntimeException {
   public PasswordTooLongException(String message) {
       super(message);
   }
}
