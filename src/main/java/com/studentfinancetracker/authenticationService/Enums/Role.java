package com.studentfinancetracker.authenticationService.Enums;

/**
 * The role written into a token: USER for a registered or logged-in user, ADMIN for a logged-in
 * administrator. SecurityConfig uses it to decide which paths a token may reach.
 *
 * Used by: AuthService.
 */
public enum Role {
    USER,
    ADMIN
}
