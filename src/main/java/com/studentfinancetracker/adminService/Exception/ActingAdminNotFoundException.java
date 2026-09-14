package com.studentfinancetracker.adminService.Exception;

/**
 * The admin named in a still-valid ADMIN token no longer exists: the account was deleted after the
 * token was issued. Answering 401 makes the client drop the dead session. This is about the caller;
 * AdminNotFoundException is about the target of an operation.
 *
 * Used by: AdminService (thrown), AdminExceptionHandler (mapped to 401).
 */
public class ActingAdminNotFoundException extends RuntimeException {

   public ActingAdminNotFoundException() {
       super("Your admin account no longer exists");
   }
}
