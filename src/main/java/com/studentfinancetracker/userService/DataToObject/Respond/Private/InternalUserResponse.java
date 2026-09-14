package com.studentfinancetracker.userService.DataToObject.Respond.Private;

import com.studentfinancetracker.userService.Enums.AccountState;
import com.studentfinancetracker.userService.Model.User;

import java.time.LocalDateTime;

/**
 * JSON shape of a user on the internal API. It includes the account state, which
 * authenticationService needs to decide whether a login is allowed, and never the password hash.
 *
 * Used by: InternalUserController, UserDataToObject. authenticationService and adminService read it
 *          into their own UserData records.
 * Uses: User.
 */
public record InternalUserResponse(
       Long userId,
       String username,
       AccountState accountState,
       LocalDateTime createdAt
) {
   public static InternalUserResponse from(User user) {
       return new InternalUserResponse(user.getId(), user.getUsername(), user.getAccountState(), user.getCreatedAt());
   }
}
