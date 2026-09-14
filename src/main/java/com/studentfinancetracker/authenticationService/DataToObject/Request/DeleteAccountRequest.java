package com.studentfinancetracker.authenticationService.DataToObject.Request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body of POST /account/delete: the password, re-entered to confirm. It holds no user id:
 * the account deleted is always the one named by the caller's token.
 *
 * Fields:
 *   - password: at most 72 characters, the same limit as every other password field.
 *
 * Used by: AuthController, AuthDataToObject.
 */
public record DeleteAccountRequest(

       @NotBlank
       @Size(max = 72)
       String password
) {
}
