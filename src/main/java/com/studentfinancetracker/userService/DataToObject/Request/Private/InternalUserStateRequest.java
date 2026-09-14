package com.studentfinancetracker.userService.DataToObject.Request.Private;

import com.studentfinancetracker.userService.Enums.AccountState;

import jakarta.validation.constraints.NotNull;

/**
 * Request body of PATCH /internal/users/{id}/state: the account state to set. DELETED is refused
 * with a 400 by UserService; only the account deletion flow sets it.
 *
 * Used by: InternalUserController, UserDataToObject.
 * Uses: AccountState.
 */
public record InternalUserStateRequest(

       @NotNull
       AccountState state
) {
}
