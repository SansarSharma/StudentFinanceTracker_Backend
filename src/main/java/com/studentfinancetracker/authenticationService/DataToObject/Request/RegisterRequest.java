package com.studentfinancetracker.authenticationService.DataToObject.Request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body of POST /auth/register: a username of at most 50 characters and a password of 8 to
 * 72 characters. The username format rule (3 to 30 characters of a-z, 0-9, underscore) is enforced
 * by userService, which owns user accounts.
 *
 * Used by: AuthController, AuthDataToObject.
 */
public record RegisterRequest(

       @NotBlank
       @Size(max = 50)
       String username,

       @NotBlank
       @Size(min = 8, max = 72)
       String password
) {
}
