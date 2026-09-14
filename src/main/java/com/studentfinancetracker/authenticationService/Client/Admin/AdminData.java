package com.studentfinancetracker.authenticationService.Client.Admin;

/**
 * The admin identity returned by adminService after a successful credential check: id and username.
 *
 * Used by: AdminRestClient, AuthService.
 */
public record AdminData(Long adminId, String username) {
}
