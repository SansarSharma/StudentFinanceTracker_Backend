package com.studentfinancetracker.adminService;

import com.studentfinancetracker.adminService.Client.Event.EventData;
import com.studentfinancetracker.adminService.Client.User.UserData;
import com.studentfinancetracker.adminService.Enums.AccountState;
import com.studentfinancetracker.adminService.Model.Admin;
import com.studentfinancetracker.testSupportService.Fixtures;

import org.junit.jupiter.params.provider.Arguments;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.params.provider.Arguments.argumentSet;

/**
 * Test data for adminService: admins, the users they moderate, and audit events.
 *
 * Flow:
 *   1. createAdminData: build every object fresh. Call it once per test, in @BeforeEach.
 *   2. getAdminData: return the data built by the last createAdminData call.
 *   3. The static Stream methods feed the parameterized tests: twinsOfAdminOne, invalidAdmins,
 *      moderationActions (state, audit event type and audit wording of each action), actorTypes
 *      (event type and the actor type the feed must show) and badBootstrapEnv (username, password
 *      and part of the expected startup error).
 *
 * Used by: every adminService test.
 * Uses: Fixtures.
 *
 * Notes:
 *   - admin_one has id 1, the same id as user 1, so a test can tell an admin id from a user id.
 *   - LARGE_ADMIN_ID is 1000, outside the range Java caches Long objects for, so ids must be
 *     compared by value.
 *   - PASSWORD_OVER_72_BYTES is 37 characters but 74 bytes in UTF-8: it passes a character limit
 *     and breaks BCrypt's 72-byte limit. PASSWORD_OF_72_BYTES is the largest password BCrypt uses
 *     in full.
 *   - EVENT_TIME is 01:30 UTC on 1 October, which is 9:30 PM on 30 September in New York, so a test
 *     can see that the feed converts the time zone.
 *   - The events include usernames that try to inject HTML, forge a second feed line, get escaped
 *     twice, or are missing.
 *   - inState returns a user as userService would answer it after a moderation call.
 *   - deletedUser ('deleted-16') is an account its owner deleted: userService lists it with state
 *     DELETED and its tombstone name, and refuses to moderate it with 409.
 */
public final class TestData {

    public static final String RAW_PASSWORD = "correct-horse-battery";
    public static final String WRONG_PASSWORD = "wrong-horse-battery";
    public static final String NEW_PASSWORD = "brand-new-password";
    public static final String NEW_HASH = "hash-of-new-password";
    public static final String DUMMY_HASH = "dummy-hash";
    public static final String PASSWORD_OVER_72_BYTES = "é".repeat(37);
    public static final String PASSWORD_OF_72_BYTES = "é".repeat(36);

    public static final Long ADMIN_ONE_ID = Fixtures.COLLIDING_ID;
    public static final Long ADMIN_TWO_ID = 2L;
    public static final Long MISSING_ADMIN_ID = 404L;
    public static final Long LARGE_ADMIN_ID = 1000L;

    public static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 1, 15, 12, 0);
    public static final Instant EVENT_TIME = Instant.parse("2026-10-01T01:30:00Z");

    private static AdminData adminData;

    private TestData() {
    }

    public static AdminData createAdminData() {
        adminData = buildAdminData();
        return adminData;
    }

    public static AdminData getAdminData() {
        if (adminData == null) {
            throw new IllegalStateException("Call TestData.createAdminData() first (in @BeforeEach).");
        }
        return adminData;
    }

    public record AdminData(Admins admins, Users users, Events events) {
    }

    public record Admins(
            Admin adminOne,
            Admin adminTwo,
            Admin largeIdAdmin,
            Map<String, Admin> twinsOfAdminOne,
            Admin twinOfAdminTwo,
            Map<String, Admin> invalidAdmins
    ) {
        public List<Admin> savedAdmins() {
            return List.of(adminOne, adminTwo, largeIdAdmin);
        }
    }

    public record Users(
            UserData sansarOne,
            UserData sansarTwo,
            UserData unknownUser,
            UserData deletedUser
    ) {
    }

    public record Events(
            EventData userBanned,
            EventData loginFailed,
            EventData adminCreated,
            EventData scriptUsername,
            EventData forgedLineUsername,
            EventData ampersandUsername,
            EventData noUsername
    ) {
    }

    private static AdminData buildAdminData() {
        Map<String, Admin> twins = new LinkedHashMap<>();
        twins.put("capitalized", unsaved("Admin_One"));
        twins.put("upper case", unsaved("ADMIN_ONE"));
        twins.put("padded with spaces", unsaved("  admin_one  "));

        Map<String, Admin> invalid = new LinkedHashMap<>();
        invalid.put("too short (2)", unsaved("ad"));
        invalid.put("too long (31)", unsaved("admin_" + "1".repeat(25)));
        invalid.put("internal space", unsaved("admin one"));
        invalid.put("dot", unsaved("admin.one"));
        invalid.put("symbol", unsaved("admin!"));
        invalid.put("Cyrillic homograph", unsaved("аdmin_one"));
        invalid.put("emoji", unsaved("admin🙂"));
        invalid.put("blank", unsaved("   "));
        invalid.put("empty", unsaved(""));
        invalid.put("null", unsaved(null));

        Admins admins = new Admins(
                saved(ADMIN_ONE_ID, "admin_one"),
                saved(ADMIN_TWO_ID, "admin_two"),
                saved(LARGE_ADMIN_ID, "admin_large"),
                twins,
                unsaved("Admin_Two"),
                invalid);

        Users users = new Users(
                new UserData(Fixtures.OWNER_USER_ID, "sansarone", AccountState.ACTIVE, CREATED_AT),
                new UserData(Fixtures.OTHER_USER_ID, "sansartwo", AccountState.ACTIVE, CREATED_AT),
                new UserData(Fixtures.MISSING_USER_ID, "unknown_user", AccountState.ACTIVE, CREATED_AT),
                new UserData(16L, "deleted-16", AccountState.DELETED, CREATED_AT));

        Events events = new Events(
                event("USER_BANNED", Fixtures.OWNER_USER_ID, "sansarone", "account banned by admin (adminId=1)"),
                event("LOGIN_FAILED", null, "sansartwo", "login failed (bad credentials)"),
                event("ADMIN_CREATED", null, "admin_two", "admin account created by admin (adminId=1)"),
                event("LOGIN_FAILED", null, "<script>alert('x')</script>", "login failed (bad credentials)"),
                event("LOGIN_FAILED", null, "evil\n[2026-01-01 1:00 AM EST] userId=1 username=admin_one — account banned",
                        "login failed (bad credentials)"),
                event("LOGIN_FAILED", null, "a&b &lt;", "login failed (bad credentials)"),
                event("ADMIN_CREATED", null, null, "admin account created at startup (bootstrap)"));

        return new AdminData(admins, users, events);
    }

    private static Admin saved(Long id, String username) {
        Admin admin = unsaved(username);
        ReflectionTestUtils.setField(admin, "id", id);
        ReflectionTestUtils.setField(admin, "createdAt", CREATED_AT);
        return admin;
    }

    private static Admin unsaved(String username) {
        return new Admin(username, "stored-hash-of-" + username);
    }

    private static EventData event(String type, Long actorUserId, String actorUsername, String message) {
        return new EventData(EVENT_TIME, type, actorUserId, actorUsername, message);
    }

    public static UserData inState(UserData user, AccountState state) {
        return new UserData(user.userId(), user.username(), state, user.createdAt());
    }

    public static Stream<Arguments> twinsOfAdminOne() {
        return buildAdminData().admins().twinsOfAdminOne().entrySet().stream()
                .map(entry -> argumentSet(entry.getKey(), entry.getValue()));
    }

    public static Stream<Arguments> invalidAdmins() {
        return buildAdminData().admins().invalidAdmins().entrySet().stream()
                .map(entry -> argumentSet(entry.getKey(), entry.getValue()));
    }

    public static Stream<Arguments> moderationActions() {
        return Stream.of(
                argumentSet("suspend", AccountState.SUSPENDED, "USER_SUSPENDED", "account suspended"),
                argumentSet("ban", AccountState.BANNED, "USER_BANNED", "account banned"),
                argumentSet("restore", AccountState.ACTIVE, "USER_RESTORED", "account restored"));
    }

    public static Stream<Arguments> actorTypes() {
        return Stream.of(
                argumentSet("user moderated", "USER_BANNED", "USER"),
                argumentSet("user restored", "USER_RESTORED", "USER"),
                argumentSet("user deleted own account", "USER_DELETED", "USER"),
                argumentSet("user login failed", "LOGIN_FAILED", "USER"),
                argumentSet("user login blocked", "LOGIN_BLOCKED", "USER"),
                argumentSet("admin created", "ADMIN_CREATED", "ADMIN"),
                argumentSet("admin login failed", "ADMIN_LOGIN_FAILED", "ADMIN"),
                argumentSet("admin deleted", "ADMIN_DELETED", "ADMIN"),
                argumentSet("admin password changed", "ADMIN_PASSWORD_CHANGED", "ADMIN"),
                argumentSet("unknown event type", "SYSTEM_STARTED", "SYSTEM"),
                argumentSet("prefix is case-sensitive", "user_banned", "SYSTEM"),
                argumentSet("no event type", null, "SYSTEM"));
    }

    public static Stream<Arguments> badBootstrapEnv() {
        String adminless = "refusing to boot adminless";
        String usernameRule = "ADMIN_BOOTSTRAP_USERNAME must be 3-30 characters";
        String passwordLength = "ADMIN_BOOTSTRAP_PASSWORD must be 8-72 characters";
        return Stream.of(
                argumentSet("username missing", "", RAW_PASSWORD, adminless),
                argumentSet("username only spaces", "   ", RAW_PASSWORD, adminless),
                argumentSet("username null", null, RAW_PASSWORD, adminless),
                argumentSet("password missing", "admin_one", "", adminless),
                argumentSet("password only spaces", "admin_one", "   ", adminless),
                argumentSet("username too short", "ad", RAW_PASSWORD, usernameRule),
                argumentSet("username with a space", "admin one", RAW_PASSWORD, usernameRule),
                argumentSet("username with a Cyrillic letter", "аdmin_one", RAW_PASSWORD, usernameRule),
                argumentSet("password 7 characters", "admin_one", "1234567", passwordLength),
                argumentSet("password 73 characters", "admin_one", "p".repeat(73), passwordLength),
                argumentSet("password over 72 bytes", "admin_one", PASSWORD_OVER_72_BYTES,
                        "ADMIN_BOOTSTRAP_PASSWORD must be at most 72 bytes"));
    }

}
