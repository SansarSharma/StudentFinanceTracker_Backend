package com.studentfinancetracker.userService.DataToObject.Request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body for registering a user and for verifying credentials on the internal API. The
 * password is capped at 72 because BCrypt ignores anything beyond 72 bytes.
 *
 * Used by: InternalUserController, UserDataToObject.
 */
public record UserRequest(

       @NotBlank
       @Size(max = 50)
       String username,

       @NotBlank
       @Size(max = 72)
       String password
) {
}
