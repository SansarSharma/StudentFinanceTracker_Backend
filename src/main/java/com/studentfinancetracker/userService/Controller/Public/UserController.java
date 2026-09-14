package com.studentfinancetracker.userService.Controller.Public;

import com.studentfinancetracker.userService.DataToObject.UserDataToObject;
import com.studentfinancetracker.userService.DataToObject.Respond.Public.UserResponse;
import org.springframework.http.ResponseEntity;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public user API for signed-in users (ROLE_USER). There is no public registration here; that goes
 * through authenticationService.
 *
 * Endpoints:
 *   - GET /users/me: the caller's own profile. The user id is read from the JWT, not from the URL,
 *     so this can only ever return the caller's own account.
 *
 * Used by: the frontend.
 * Uses: UserDataToObject.
 */
@RestController
@RequestMapping("/users")
public class UserController {

   private final UserDataToObject userDataToObject;

   public UserController(UserDataToObject userDataToObject) {
       this.userDataToObject = userDataToObject;
   }

   @GetMapping("/me")
   public ResponseEntity<UserResponse> me(@AuthenticationPrincipal Long userId) {
       return ResponseEntity.ok(userDataToObject.get(userId));
   }

}
