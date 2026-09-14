package com.studentfinancetracker.adminService.Exception;

/**
 * A moderation action targeted a user who has deleted their account. A deleted account can never
 * change state again, so it cannot be suspended, banned or restored.
 *
 * Used by: UserRestClient (thrown when userService answers 409), AdminExceptionHandler (mapped to
 *          409).
 */
public class UserAccountDeletedException extends RuntimeException {

   public UserAccountDeletedException(Long id) {
       super("Account is deleted: " + id);
   }

}
