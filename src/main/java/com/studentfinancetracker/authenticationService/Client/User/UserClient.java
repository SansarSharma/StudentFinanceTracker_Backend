package com.studentfinancetracker.authenticationService.Client.User;

/**
 * What authenticationService needs from userService: register a user, verify a username and
 * password, read a user by id (null when the user does not exist), and the two steps of an account
 * deletion: check the password of a signed-in user, and mark the account deleted.
 *
 * Used by: AuthService (register, verify), AccountStateCache (fetchById), AccountDeletionService
 *          (checkPassword, markDeleted). Implemented by UserRestClient.
 */
public interface UserClient {

   UserData register(String username, String password);

   UserData verify(String username, String password);

   UserData fetchById(Long userId);

   UserData checkPassword(Long userId, String password);

   UserData markDeleted(Long userId);

}
