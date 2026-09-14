package com.studentfinancetracker.adminService.Service;

import com.studentfinancetracker.adminService.Client.Event.EventClient;
import com.studentfinancetracker.adminService.Client.Event.EventData;
import com.studentfinancetracker.adminService.Client.User.UserClient;
import com.studentfinancetracker.adminService.Client.User.UserData;
import com.studentfinancetracker.adminService.Enums.AccountState;
import com.studentfinancetracker.adminService.Exception.*;
import com.studentfinancetracker.adminService.Model.Admin;
import com.studentfinancetracker.adminService.Repository.AdminRepository;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Business logic of the admin panel: administrator accounts and the moderation of user accounts.
 * Administrators are separate from users, with their own table and their own credentials. Admins
 * govern accounts and see activity; they have no access to users' financial data.
 *
 * Flow:
 *   1. verifyCredentials: check an admin's username and password for authenticationService. An
 *      unknown username and a wrong password give the same error and take the same time. It runs
 *      without a transaction: one read by username, then the password comparison in memory, so no
 *      database connection is held while BCrypt works.
 *   2. suspendUser, banUser, restoreUser: check that the acting admin still exists, set the user's
 *      account state through userService, then record in the audit log which admin did it. The
 *      user's data is kept. A user who deleted their account cannot be moderated: userService
 *      answers 409, which reaches the admin as 409 and records nothing.
 *   3. listUsers, getUser, listEvents: reads passed on to userService and to the audit log.
 *   4. createAdmin: check that the acting admin still exists, then register the new admin. The
 *      password must be 8 to 72 characters (checked by CreateAdminRequest) and at most 72 bytes;
 *      the username is trimmed and lowercased, must be 3 to 30 characters of a-z, 0-9 and
 *      underscore, and must be free. Recorded in the audit log.
 *   5. changePassword: check that the acting admin still exists, then change that admin's own
 *      password. The current password must match (400 if it does not) and the new one may be at
 *      most 72 bytes. Recorded in the audit log. An admin deleted between the existence check and
 *      the read of their account still gets 401.
 *   6. deleteAdmin: check that the acting admin still exists. An admin cannot delete their own
 *      account (400), the target must exist (404), and the last remaining admin is never deleted
 *      (409). Recorded in the audit log.
 *   7. seedBootstrapAdmin: create the first admin at startup, for AdminBootstrapRunner.
 *
 * Used by: AdminDataToObject (for AdminController and InternalAdminController),
 *          AdminBootstrapRunner.
 * Uses: AdminRepository, PasswordEncoder (userService's PasswordConfig), UserClient, EventClient.
 *
 * Notes:
 *   - Admin tokens are not checked against the database on every request, so the token of a deleted
 *     admin stays valid until it expires (up to an hour). That is why every write first checks that
 *     the acting admin still exists and answers 401 if not.
 *   - The last-admin check cannot trigger while self-deletion is forbidden. It is kept as its own
 *     guard because an application without any admin cannot be recovered through the API. It takes
 *     no lock, so two admins deleting each other at the same moment can both pass it and leave no
 *     admin until the next start re-seeds one from ADMIN_BOOTSTRAP_USERNAME /
 *     ADMIN_BOOTSTRAP_PASSWORD. That rare, recoverable case is accepted.
 *   - Audit records are best-effort: a failure to write one is logged and never blocks the action.
 *   - The unknown-username comparison runs against dummyHash, a real BCrypt hash encoded once in the
 *     constructor, and its result is ignored on purpose. Removing that call, or replacing the hash
 *     with a literal, would let response time reveal which usernames exist.
 */
@Service
public class AdminService {

    private final AdminRepository adminRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserClient userClient;
    private final EventClient eventClient;
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-z0-9_]{3,30}$");
    private final String dummyHash;
    private static final int MAX_PASSWORD_BYTES = 72;

    public AdminService(AdminRepository adminRepository, PasswordEncoder passwordEncoder,
                        UserClient userClient, EventClient eventClient) {
        this.adminRepository = adminRepository;
        this.passwordEncoder = passwordEncoder;
        this.userClient = userClient;
        this.eventClient = eventClient;
        this.dummyHash = passwordEncoder.encode("sft-dummy-admin");
    }

    public Admin register(String username, String rawPassword) {
        requirePasswordWithinByteLimit(rawPassword);
        String normalized = normalize(username);
        requireValidUsername(normalized);
        if (adminRepository.existsByUsername(normalized)) {
            throw new AdminUsernameAlreadyTakenException(normalized);
        }
        return adminRepository.save(new Admin(normalized, passwordEncoder.encode(rawPassword)));
    }

    public Admin verifyCredentials(String username, String rawPassword) {
        Admin admin = adminRepository.findByUsername(normalize(username)).orElse(null);
        if (admin == null) {
            passwordEncoder.matches(rawPassword, dummyHash);
            throw new InvalidCredentialsException();
        }
        if (!passwordEncoder.matches(rawPassword, admin.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }
        return admin;
    }

    private void requireValidUsername(String normalized) {
        if (normalized == null || !USERNAME_PATTERN.matcher(normalized).matches()) {
            throw new InvalidUsernameException(
                    "Username must be 3-30 characters using only lowercase letters, digits, and underscore.");
        }
    }

    private String normalize(String username) {
        return username == null ? null : username.strip().toLowerCase(Locale.ROOT);
    }

    public UserData suspendUser(Long userId, Long adminId) {
        return moderate(userId, AccountState.SUSPENDED, adminId, "USER_SUSPENDED", "account suspended");
    }

    public UserData banUser(Long userId, Long adminId) {
        return moderate(userId, AccountState.BANNED, adminId, "USER_BANNED", "account banned");
    }

    public UserData restoreUser(Long userId, Long adminId) {
        return moderate(userId, AccountState.ACTIVE, adminId, "USER_RESTORED", "account restored");
    }

    private UserData moderate(Long userId, AccountState state, Long adminId, String eventType, String action) {
        requireActingAdminExists(adminId);
        UserData user = userClient.setState(userId, state);
        eventClient.record(eventType, user.userId(), user.username(), action + " by admin (adminId=" + adminId + ")");
        return user;
    }

    public List<UserData> listUsers() {
        return userClient.listUsers();
    }

    public UserData getUser(Long userId) {
        return userClient.getUser(userId);
    }

    public List<EventData> listEvents() {
        return eventClient.listRecent();
    }

    public Admin seedBootstrapAdmin(String username, String rawPassword) {
        Admin admin = register(username, rawPassword);
        eventClient.record("ADMIN_CREATED", null, admin.getUsername(),
                "admin account created at startup (bootstrap)");
        return admin;
    }

    public Admin createAdmin(String username, String rawPassword, Long creatorAdminId) {
        requireActingAdminExists(creatorAdminId);
        Admin admin = register(username, rawPassword);
        eventClient.record("ADMIN_CREATED", null, admin.getUsername(),
                "admin account created by admin (adminId=" + creatorAdminId + ")");
        return admin;
    }

    public Admin changePassword(Long adminId, String currentRawPassword, String newRawPassword) {
        requireActingAdminExists(adminId);
        Admin admin = adminRepository.findById(adminId).orElseThrow(ActingAdminNotFoundException::new);
        if (!passwordEncoder.matches(currentRawPassword, admin.getPasswordHash())) {
            throw new IncorrectCurrentPasswordException();
        }
        requirePasswordWithinByteLimit(newRawPassword);
        admin.changePasswordHash(passwordEncoder.encode(newRawPassword));
        adminRepository.save(admin);
        eventClient.record("ADMIN_PASSWORD_CHANGED", null, admin.getUsername(),
                "admin password changed (adminId=" + adminId + ")");
        return admin;
    }

    public Admin deleteAdmin(Long targetAdminId, Long actingAdminId) {
        requireActingAdminExists(actingAdminId);
        if (targetAdminId.equals(actingAdminId)) {
            throw new SelfDeletionNotAllowedException();
        }
        Admin target = adminRepository.findById(targetAdminId)
                .orElseThrow(() -> new AdminNotFoundException(targetAdminId));
        if (adminRepository.count() <= 1) {
            throw new LastAdminException();
        }
        adminRepository.delete(target);
        eventClient.record("ADMIN_DELETED", null, target.getUsername(),
                "admin account deleted by admin (adminId=" + actingAdminId + ")");
        return target;
    }

    private void requireActingAdminExists(Long actingAdminId) {
        if (actingAdminId == null || !adminRepository.existsById(actingAdminId)) {
            throw new ActingAdminNotFoundException();
        }
    }

    private void requirePasswordWithinByteLimit(String rawPassword) {
        if (rawPassword != null
                && rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new PasswordTooLongException("Password exceeds the " + MAX_PASSWORD_BYTES + "-byte limit.");
        }
    }

}
