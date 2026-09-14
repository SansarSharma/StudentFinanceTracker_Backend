package com.studentfinancetracker.adminService.Exception;

/**
 * No admin exists with the given id.
 *
 * Used by: AdminService (thrown), AdminExceptionHandler (mapped to 404).
 */
public class AdminNotFoundException extends RuntimeException {

   public AdminNotFoundException(Long id) {
       super("Admin not found: " + id);
   }
}
