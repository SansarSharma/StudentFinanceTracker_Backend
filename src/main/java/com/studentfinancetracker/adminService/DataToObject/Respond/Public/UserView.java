package com.studentfinancetracker.adminService.DataToObject.Respond.Public;

import com.studentfinancetracker.adminService.Client.User.UserData;
import com.studentfinancetracker.adminService.Enums.AccountState;

import java.time.LocalDateTime;

/**
 * JSON shape of a user in the admin panel: id, username, account state and creation time. It holds
 * no financial data.
 *
 * Used by: AdminController, AdminDataToObject.
 * Uses: UserData, AccountState.
 */
public record UserView(
       Long userId,
       String username,
       AccountState accountState,
       LocalDateTime createdAt
) {
   public static UserView from(UserData user) {
       return new UserView(user.userId(), user.username(), user.accountState(), user.createdAt());
   }
}
