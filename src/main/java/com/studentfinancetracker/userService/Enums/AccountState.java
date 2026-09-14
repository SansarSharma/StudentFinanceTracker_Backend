package com.studentfinancetracker.userService.Enums;

/**
 * State of a user account. Mirrors the chk_users_account_state database constraint. A SUSPENDED or
 * BANNED account is locked out of the application, but its data is kept. A DELETED account is a
 * tombstone: the user deleted it, its data is gone, and only the row with its id remains.
 *
 * Used by: User, UserService, InternalUserStateRequest, InternalUserResponse, UserResponse.
 *
 * Notes:
 *   - DELETED is final. Only the account deletion flow sets it, and no state change can leave it.
 *   - adminService keeps its own copy of this enum; the names must stay identical.
 */
public enum AccountState {
   ACTIVE,
   SUSPENDED,
   BANNED,
   DELETED
}
