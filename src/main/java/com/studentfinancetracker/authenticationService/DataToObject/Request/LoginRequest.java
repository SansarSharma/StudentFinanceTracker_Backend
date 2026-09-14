package com.studentfinancetracker.authenticationService.DataToObject.Request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body of POST /auth/login and POST /auth/admin/login.
 *
 * Fields:
 *   - username: at most 50 characters, the width of the username columns, so every existing account
 *     still fits. The value becomes part of a rate-limit key that is kept for minutes, so it must
 *     be bounded. The registration format rule is deliberately not applied here: a login must not
 *     reveal whether a name is well formed.
 *   - password: at most 72 characters, the same limit registration applies. No stored password is
 *     longer, so a longer one can never be correct, and it is refused here with a 400.
 *
 * Used by: AuthController, AuthDataToObject.
 */
public record LoginRequest(

       @NotBlank
       @Size(max = 50)
       String username,

       @NotBlank
       @Size(max = 72)
       String password
) {
}
