package com.studentfinancetracker.authenticationService.Client.Event;

/**
 * Records a notable event (a failed or blocked login, the start of a login cooldown, or an account
 * deleted by its user) in systemService's audit log. Recording is best-effort and never fails the
 * caller.
 *
 * Used by: AuthService, AuthRateLimitGuard, AccountDeletionService. Implemented by EventRestClient.
 */
public interface EventClient {

   void record(String eventType, Long actorUserId, String actorUsername, String message);

}
