package com.studentfinancetracker.adminService.Client.User;

import com.studentfinancetracker.adminService.Enums.AccountState;

import java.time.LocalDateTime;


/**
 * adminService's own record for a user as returned by userService: id, username, account state,
 * creation time.
 *
 * Used by: UserRestClient, AdminService, UserView.
 * Uses: AccountState.
 */
public record UserData(
       Long userId,
       String username,
       AccountState accountState,
       LocalDateTime createdAt
) {
}
