package com.studentfinancetracker.userService.DataToObject.Respond.Public;

import com.studentfinancetracker.userService.Enums.AccountState;
import com.studentfinancetracker.userService.Model.User;

import java.time.LocalDateTime;

/**
 * JSON shape of a user on the public API (GET /users/me). It never contains the password hash.
 *
 * Used by: UserController, UserDataToObject.
 * Uses: User.
 */
public record UserResponse(
       Long id,
       String username,
       AccountState accountState,
       LocalDateTime createdAt
) {
   public static UserResponse from(User user) {
       return new UserResponse(user.getId(), user.getUsername(), user.getAccountState(), user.getCreatedAt());
   }
}
