package com.studentfinancetracker.adminService.DataToObject.Request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body for verifying an admin's credentials on the internal API: a username of at most 50
 * characters and a password of at most 72. There is deliberately no minimum length, so an admin
 * whose password predates the 8-character rule can still log in. Creating an admin uses
 * CreateAdminRequest, which does enforce the minimum.
 *
 * Used by: InternalAdminController, AdminDataToObject.
 */
public record AdminRequest(

        @NotBlank
        @Size(max = 50)
        String username,

        @NotBlank
        @Size(max = 72)
        String password
) {
}