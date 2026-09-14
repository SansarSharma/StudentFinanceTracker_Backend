package com.studentfinancetracker.adminService.Client.User;

import com.studentfinancetracker.adminService.Enums.AccountState;

import java.util.List;

/**
 * What adminService needs from userService: set a user's account state, list all users, read one
 * user.
 *
 * Used by: AdminService. Implemented by UserRestClient.
 */
public interface UserClient {

   UserData setState(Long userId, AccountState state);

   List<UserData> listUsers();

   UserData getUser(Long userId);
}
