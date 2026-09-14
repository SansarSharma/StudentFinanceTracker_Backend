package com.studentfinancetracker.userService.Controller.Private;

import com.studentfinancetracker.userService.DataToObject.UserDataToObject;
import com.studentfinancetracker.userService.DataToObject.Request.Private.InternalUserStateRequest;
import com.studentfinancetracker.userService.DataToObject.Request.Private.PasswordCheckRequest;
import com.studentfinancetracker.userService.DataToObject.Request.UserRequest;
import com.studentfinancetracker.userService.DataToObject.Respond.Private.InternalUserResponse;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Service-to-service user API, reachable only on the internal port with a valid service token.
 *
 * Endpoints:
 *   - POST /internal/users: register a user. Called by authenticationService.
 *   - POST /internal/users/verify: check a username and password; answers the user with its account
 *     state, or 401. Called by authenticationService.
 *   - GET /internal/users/{id}: read one user. Called by authenticationService and adminService.
 *   - GET /internal/users: list all users. Called by adminService.
 *   - PATCH /internal/users/{id}/state: set the account state. Called by adminService. A deleted
 *     account answers 409, and DELETED as the target state answers 400.
 *   - POST /internal/users/{id}/password-check: check the password the user re-entered before
 *     deleting their account; answers the user, or 401 when the password does not match. Called by
 *     authenticationService.
 *   - POST /internal/users/{id}/delete: turn the account into a tombstone (DELETED, username
 *     'deleted-<id>', unknown password). Calling it again changes nothing. Called by
 *     authenticationService.
 *
 * Used by: authenticationService, adminService (over REST).
 * Uses: UserDataToObject.
 */
@RestController
@RequestMapping("/internal/users")
public class InternalUserController {

   private final UserDataToObject userDataToObject;

   public InternalUserController(UserDataToObject userDataToObject) {
       this.userDataToObject = userDataToObject;
   }

   @PostMapping
   public ResponseEntity<InternalUserResponse> register(@Valid @RequestBody UserRequest request) {
       return ResponseEntity.ok(userDataToObject.registerInternal(request));
   }

   @PostMapping("/verify")
   public ResponseEntity<InternalUserResponse> verify(@Valid @RequestBody UserRequest request) {
       return ResponseEntity.ok(userDataToObject.verifyInternal(request));
   }

   @PatchMapping("/{id}/state")
   public ResponseEntity<InternalUserResponse> setState(@PathVariable Long id,
                                                        @Valid @RequestBody InternalUserStateRequest request) {
       return ResponseEntity.ok(userDataToObject.setState(id, request));
   }

   @GetMapping
   public ResponseEntity<List<InternalUserResponse>> list() {
       return ResponseEntity.ok(userDataToObject.listInternal());
   }

   @GetMapping("/{id}")
   public ResponseEntity<InternalUserResponse> get(@PathVariable Long id) {
       return ResponseEntity.ok(userDataToObject.getInternal(id));
   }

   @PostMapping("/{id}/password-check")
   public ResponseEntity<InternalUserResponse> checkPassword(@PathVariable Long id,
                                                             @Valid @RequestBody PasswordCheckRequest request) {
       return ResponseEntity.ok(userDataToObject.checkPasswordInternal(id, request));
   }

   @PostMapping("/{id}/delete")
   public ResponseEntity<InternalUserResponse> markDeleted(@PathVariable Long id) {
       return ResponseEntity.ok(userDataToObject.markDeletedInternal(id));
   }

}
