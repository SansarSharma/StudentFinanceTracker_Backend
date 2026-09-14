package com.studentfinancetracker.authenticationService.Client.User;

/**
 * The user identity returned by userService: id, username and account state. The state is kept as
 * plain text and compared with ACTIVE.
 *
 * Used by: UserRestClient, AuthService, AccountStateCache.
 */
public record UserData(Long userId, String username, String accountState) {
}
