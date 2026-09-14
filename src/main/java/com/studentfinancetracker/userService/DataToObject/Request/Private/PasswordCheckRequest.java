package com.studentfinancetracker.userService.DataToObject.Request.Private;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body of POST /internal/users/{id}/password-check: the password the user re-entered to
 * confirm deleting their account. The user is named by the id in the path, never by this body. The
 * password is capped at 72 characters, the same limit as everywhere else a password is accepted.
 *
 * Used by: InternalUserController, UserDataToObject. Sent by authenticationService.
 */
public record PasswordCheckRequest(

       @NotBlank
       @Size(max = 72)
       String password
) {
}
