package com.studentfinancetracker.adminService.Exception;

/**
 * An admin tried to delete their own account. Only another admin can do that.
 *
 * Used by: AdminService (thrown), AdminExceptionHandler (mapped to 400).
 */
public class SelfDeletionNotAllowedException extends RuntimeException {

   public SelfDeletionNotAllowedException() {
       super("An admin cannot delete their own account");
   }
}
