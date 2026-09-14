package com.studentfinancetracker.adminService.Enums;

/**
 * adminService's own copy of the user account states. Modules share no types; the names must match
 * userService's so the JSON exchanged between the two can be read. DELETED marks an account its
 * user deleted: it appears in the user list and cannot be moderated.
 *
 * Used by: AdminService, UserClient, UserData, UserView.
 */
public enum AccountState {
   ACTIVE,
   SUSPENDED,
   BANNED,
   DELETED
}
