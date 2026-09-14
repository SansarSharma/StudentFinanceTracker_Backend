package com.studentfinancetracker.authenticationService.DataToObject;

import com.studentfinancetracker.authenticationService.DataToObject.Request.DeleteAccountRequest;
import com.studentfinancetracker.authenticationService.DataToObject.Request.LoginRequest;
import com.studentfinancetracker.authenticationService.DataToObject.Request.RegisterRequest;
import com.studentfinancetracker.authenticationService.DataToObject.Respond.TokenResponse;
import com.studentfinancetracker.authenticationService.Service.AccountDeletionService;
import com.studentfinancetracker.authenticationService.Service.AuthService;

import org.springframework.stereotype.Component;

/**
 * Sits between AuthController and the services: unpacks the request records, calls AuthService and
 * wraps the issued token in a TokenResponse, or passes an account deletion to
 * AccountDeletionService with the caller id taken from the token.
 *
 * Used by: AuthController.
 * Uses: AuthService, AccountDeletionService, TokenResponse.
 */
@Component
public class AuthDataToObject {

   private final AuthService authService;
   private final AccountDeletionService accountDeletionService;

   public AuthDataToObject(AuthService authService, AccountDeletionService accountDeletionService) {
       this.authService = authService;
       this.accountDeletionService = accountDeletionService;
   }

   public TokenResponse register(RegisterRequest request) {
       return TokenResponse.bearer(authService.register(request.username(), request.password()));
   }

   public TokenResponse login(LoginRequest request) {
       return TokenResponse.bearer(authService.login(request.username(), request.password()));
   }

   public TokenResponse adminLogin(LoginRequest request) {
       return TokenResponse.bearer(authService.adminLogin(request.username(), request.password()));
   }

   public void deleteAccount(Long callerId, DeleteAccountRequest request) {
       accountDeletionService.deleteAccount(callerId, request.password());
   }

}
