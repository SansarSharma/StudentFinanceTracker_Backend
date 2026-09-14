package com.studentfinancetracker.authenticationService.Client.Admin;

/**
 * What authenticationService needs from adminService: verify an admin's username and password.
 *
 * Used by: AuthService. Implemented by AdminRestClient.
 */
public interface AdminClient {

   AdminData verify(String username, String password);

}
