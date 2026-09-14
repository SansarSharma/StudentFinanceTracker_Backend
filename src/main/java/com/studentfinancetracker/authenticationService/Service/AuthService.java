package com.studentfinancetracker.authenticationService.Service;

import com.studentfinancetracker.authenticationService.Client.Admin.AdminClient;
import com.studentfinancetracker.authenticationService.Client.Admin.AdminData;
import com.studentfinancetracker.authenticationService.Client.Event.EventClient;
import com.studentfinancetracker.authenticationService.Client.User.UserClient;
import com.studentfinancetracker.authenticationService.Client.User.UserData;
import com.studentfinancetracker.authenticationService.Enums.Role;
import com.studentfinancetracker.authenticationService.Exception.AccountNotActiveException;
import com.studentfinancetracker.authenticationService.Exception.InvalidCredentialsException;
import com.studentfinancetracker.authenticationService.Utility.UsernameFolding;

import org.springframework.stereotype.Service;

import java.util.Locale;

/**
 * Issues tokens. It holds no credentials itself: user passwords are checked by userService and
 * admin passwords by adminService, and this service turns a successful check into a signed JWT.
 *
 * Flow:
 *   1. register: create the user through userService and issue a USER token for the new account.
 *   2. login: ask userService to verify the username and password. A failed check is recorded in
 *      the audit log and answered with 401.
 *   3. login, continued: the verified user's account state is written into the AccountStateCache. A
 *      suspended or banned account is recorded in the audit log and answered with 403; an active
 *      account gets a USER token. The password is always checked first, so the state of an account
 *      is only revealed to someone who knows its password.
 *   4. adminLogin: ask adminService to verify the credentials. A failed check is recorded and
 *      answered with 401; otherwise an ADMIN token is issued.
 *
 * Used by: AuthDataToObject, on behalf of AuthController.
 * Uses: UserClient, AdminClient, EventClient, JwtService, AccountStateCache, UsernameFolding.
 *
 * Notes:
 *   - Writing the state into the cache at login means a user who has just been restored is not
 *     turned away by a stale cache entry, and a blocked login makes the block effective for that
 *     user's other sessions at once.
 *   - Failed logins are recorded under the folded username, so different spellings of one account
 *     appear under one name in the audit feed.
 *   - Audit records are best-effort: a failure to write one never blocks a login.
 */
@Service
public class AuthService {

    private static final String ACTIVE = "ACTIVE";

    private final UserClient userClient;
    private final AdminClient adminClient;
    private final EventClient eventClient;
    private final JwtService jwtService;
    private final AccountStateCache accountStateCache;

    public AuthService(UserClient userClient, AdminClient adminClient, EventClient eventClient,
                       JwtService jwtService, AccountStateCache accountStateCache) {
        this.userClient = userClient;
        this.adminClient = adminClient;
        this.eventClient = eventClient;
        this.jwtService = jwtService;
        this.accountStateCache = accountStateCache;
    }

    public String register(String username, String password) {
        UserData user = userClient.register(username, password);
        return jwtService.issue(user.userId(), Role.USER.name());
    }

    public String login(String username, String password) {
        UserData user;
        try {
            user = userClient.verify(username, password);
        } catch (InvalidCredentialsException e) {
            eventClient.record("LOGIN_FAILED", null, UsernameFolding.auditName(username),
                    "login failed (bad credentials)");
            throw e;
        }
        boolean active = ACTIVE.equals(user.accountState());
        accountStateCache.record(user.userId(), active);
        if (!active) {
            eventClient.record("LOGIN_BLOCKED", user.userId(), user.username(),
                    "login blocked (account " + user.accountState().toLowerCase(Locale.ROOT) + ")");
            throw new AccountNotActiveException(user.accountState());
        }
        return jwtService.issue(user.userId(), Role.USER.name());
    }

    public String adminLogin(String username, String password) {
        AdminData admin;
        try {
            admin = adminClient.verify(username, password);
        } catch (InvalidCredentialsException e) {
            eventClient.record("ADMIN_LOGIN_FAILED", null, UsernameFolding.auditName(username),
                    "admin login failed (bad credentials)");
            throw e;
        }
        return jwtService.issue(admin.adminId(), Role.ADMIN.name());
    }

}
