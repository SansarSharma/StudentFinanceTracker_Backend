package com.studentfinancetracker.authenticationService.DataToObject.Respond;

/**
 * JSON answer of register and login: the JWT and the token type Bearer. The client sends the token
 * back in the Authorization header of every later request.
 *
 * Used by: AuthController, AuthDataToObject.
 */
public record TokenResponse(
       String token,
       String tokenType
) {
   public static TokenResponse bearer(String token) {
       return new TokenResponse(token, "Bearer");
   }
}
