package com.studentfinancetracker.authenticationService.Service;

import com.studentfinancetracker.authenticationService.Client.Csv.CsvClient;
import com.studentfinancetracker.authenticationService.Client.Event.EventClient;
import com.studentfinancetracker.authenticationService.Client.User.UserClient;
import com.studentfinancetracker.authenticationService.Client.User.UserData;
import com.studentfinancetracker.authenticationService.Client.Worksheet.WorksheetClient;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Deletes a signed-in user's own account, at once and for good. The users row stays as a tombstone
 * (state DELETED, username 'deleted-<id>', a password nobody knows); the user's worksheets,
 * transactions and stored CSV snapshots are deleted; the audit history is kept. The id always comes
 * from the caller's token, never from the request.
 *
 * Flow (step 1, the account-delete rate limit, and the 72-byte password check run in
 * AuthController before this class is called):
 *   2. Check the password through userService. A wrong password answers 400 and nothing else
 *      happens.
 *   3. Delete the user's stored CSV snapshots (csvService).
 *   4. Delete the user's worksheets (worksheetService); their transactions go with them.
 *   5. Mark the account deleted (userService).
 *   6. Record the user as not active in the AccountStateCache, so every other open session of the
 *      user is refused with 401 from its next request.
 *   7. Run steps 3 and 4 again, to remove anything another session created while steps 3 to 5 ran.
 *   8. Record USER_DELETED in the audit log with the user's id and original username.
 *
 * Used by: AuthDataToObject, on behalf of AuthController.
 * Uses: UserClient, CsvClient, WorksheetClient, AccountStateCache, EventClient.
 *
 * Notes:
 *   - A failure in steps 2 to 5 stops the deletion and is returned to the caller (503 for a failed
 *     service call). The account is still ACTIVE, so the user can simply try again: both purges
 *     delete whatever is left, and deleting nothing is a success.
 *   - A failure in step 7 does not fail the request: the account is already deleted and locked out,
 *     so the answer is still a success. The failure is logged as a warning with the user id, and
 *     data created during the deletion may remain under the tombstone.
 *   - A request of another session that passed the token check before step 6 can still finish
 *     after step 7 and leave a row behind. That window is a single request long and is accepted.
 *   - Deliberately not transactional: every step is a call to another service, and no database
 *     connection may be held across one.
 *   - The audit record is best-effort, like every other: failing to write it never fails the
 *     deletion.
 */
@Service
public class AccountDeletionService {

    private static final Logger log = LoggerFactory.getLogger(AccountDeletionService.class);

    private final UserClient userClient;
    private final CsvClient csvClient;
    private final WorksheetClient worksheetClient;
    private final AccountStateCache accountStateCache;
    private final EventClient eventClient;

    public AccountDeletionService(UserClient userClient, CsvClient csvClient, WorksheetClient worksheetClient,
                                  AccountStateCache accountStateCache, EventClient eventClient) {
        this.userClient = userClient;
        this.csvClient = csvClient;
        this.worksheetClient = worksheetClient;
        this.accountStateCache = accountStateCache;
        this.eventClient = eventClient;
    }

    public void deleteAccount(Long userId, String password) {
        UserData user = userClient.checkPassword(userId, password);

        purgeData(userId);
        userClient.markDeleted(userId);
        accountStateCache.record(userId, false);

        try {
            purgeData(userId);
        } catch (Exception e) {
            log.warn("Account of userId={} is deleted, but the second purge failed - rows created during the "
                    + "deletion may remain: {}", userId, e.toString());
        }

        eventClient.record("USER_DELETED", userId, user.username(), "account deleted by user");
    }

    private void purgeData(Long userId) {
        csvClient.purgeStoredByUser(userId);
        worksheetClient.purgeByUser(userId);
    }

}
