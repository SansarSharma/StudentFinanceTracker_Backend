package com.studentfinancetracker.userService;

import com.studentfinancetracker.testSupportService.Fixtures;
import com.studentfinancetracker.userService.Enums.AccountState;
import com.studentfinancetracker.userService.Model.User;

import org.junit.jupiter.params.provider.Arguments;

import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.params.provider.Arguments.argumentSet;

/**
 * Test data for userService: stored users, usernames typed in messy ways, usernames that break the
 * format rule, and the names that test the reserved-name rule. Each user carries its own id,
 * createdAt and stored hash, so tests assert against the user object rather than hard-coded
 * strings.
 *
 * Flow:
 *   1. createUsers: build every user fresh. Call it once per test, in @BeforeEach.
 *   2. getUsers: return the users built by the last createUsers call.
 *   3. The static Stream methods feed the parameterized tests, each with its own fresh users:
 *      validNewUsers (two ordinary names and the 3 and 30 character limits), twinsOfUserOne,
 *      invalidUsers and nonActiveUsers (the suspended and the banned user). reservedUsernames,
 *      allowedUsernames and acceptedFalsePositives feed the reserved-name tests.
 *
 * Used by: every userService test.
 * Uses: Fixtures.
 *
 * Notes:
 *   - validUserOne is 'sansarone' (user 5) and validUserTwo is 'sansartwo' (user 7). minLengthUser
 *     has exactly 3 characters and maxLengthUser exactly 30.
 *   - legacyUser ('legacy.user') was created before the username rule and must still be able to log
 *     in. deletedUser ('deleted-16') is an account already deleted: its tombstone name breaks the
 *     username rule, so nobody can register it. unknownUser is never in the repository. savedUsers
 *     lists everyone who would exist in the database.
 *   - twinsOfUserOne are messy ways to type 'sansarone': capitalized, upper case, padded with
 *     spaces, and wrapped in a tab and a newline. twinOfUserTwo is 'SansarTwo'.
 *   - invalidUsers break the rule of 3 to 30 characters of a-z, 0-9 and underscore: too short, too
 *     long, a space, a dot, a hyphen, a symbol, an email-like name, a Cyrillic homograph, a Turkish
 *     dotted I, an emoji, blank, empty and null.
 *   - reservedUsernames must be refused: a reserved word on its own, between underscores, as a
 *     prefix or a suffix, spelled with lookalike digits, spelled out one letter at a time, and the
 *     app's own name. allowedUsernames must pass, including one that contains a reserved word only
 *     in the middle of a word. acceptedFalsePositives are ordinary names the rule refuses on
 *     purpose; they are pinned so the trade-off stays visible.
 */
public final class TestData {

    public static final String RAW_PASSWORD = "correct-horse-battery";
    public static final String WRONG_PASSWORD = "wrong-horse-battery";
    public static final String NEW_HASH = "hash-of-correct-horse-battery";
    public static final String DUMMY_HASH = "dummy-hash";
    public static final String TOMBSTONE_HASH = "hash-of-random-tombstone-secret";
    public static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 1, 15, 12, 0);

    private static Users users;

    private TestData() {
    }

    public static Users createUsers() {
        users = buildUsers();
        return users;
    }

    public static Users getUsers() {
        if (users == null) {
            throw new IllegalStateException("Call TestData.createUsers() first (in @BeforeEach).");
        }
        return users;
    }

    public record Users(
            User validUserOne,
            User validUserTwo,
            User minLengthUser,
            User maxLengthUser,
            User suspendedUser,
            User bannedUser,
            User legacyUser,
            User deletedUser,
            User unknownUser,
            Map<String, User> twinsOfUserOne,
            User twinOfUserTwo,
            Map<String, User> invalidUsers
    ) {
        public List<User> savedUsers() {
            return List.of(validUserOne, validUserTwo, minLengthUser, maxLengthUser,
                    suspendedUser, bannedUser, legacyUser, deletedUser);
        }
    }

    private static Users buildUsers() {
        Map<String, User> twins = new LinkedHashMap<>();
        twins.put("capitalized", unsaved("SansarOne"));
        twins.put("upper case", unsaved("SANSARONE"));
        twins.put("padded with spaces", unsaved("  sansarone  "));
        twins.put("tab and newline", unsaved("\tSansarOne\n"));

        Map<String, User> invalid = new LinkedHashMap<>();
        invalid.put("too short (2)", unsaved("sa"));
        invalid.put("too long (31)", unsaved("sansar_" + "1".repeat(24)));
        invalid.put("internal space", unsaved("sansar one"));
        invalid.put("dot", unsaved("sansar.one"));
        invalid.put("hyphen", unsaved("sansar-one"));
        invalid.put("symbol", unsaved("sansartwo!"));
        invalid.put("email-like", unsaved("sansartwo@mail"));
        invalid.put("Cyrillic homograph", unsaved("сансар"));
        invalid.put("Turkish dotted I", unsaved("İsansar"));
        invalid.put("emoji", unsaved("sansartwo🙂"));
        invalid.put("blank", unsaved("   "));
        invalid.put("empty", unsaved(""));
        invalid.put("null", unsaved(null));

        return new Users(
                saved(Fixtures.OWNER_USER_ID, "sansarone", AccountState.ACTIVE),
                saved(Fixtures.OTHER_USER_ID, "sansartwo", AccountState.ACTIVE),
                saved(11L, "sam", AccountState.ACTIVE),
                saved(12L, "sansar_" + "1".repeat(23), AccountState.ACTIVE),
                saved(13L, "suspended_user", AccountState.SUSPENDED),
                saved(14L, "banned_user", AccountState.BANNED),
                saved(15L, "legacy.user", AccountState.ACTIVE),
                saved(16L, "deleted-16", AccountState.DELETED),
                saved(Fixtures.MISSING_USER_ID, "unknown_user", AccountState.ACTIVE),
                twins,
                unsaved("SansarTwo"),
                invalid);
    }

    private static User saved(Long id, String username, AccountState state) {
        User user = unsaved(username);
        user.setAccountState(state);
        ReflectionTestUtils.setField(user, "id", id);
        ReflectionTestUtils.setField(user, "createdAt", CREATED_AT);
        return user;
    }

    private static User unsaved(String username) {
        return new User(username, "stored-hash-of-" + username);
    }

    public static Stream<Arguments> validNewUsers() {
        Users u = buildUsers();
        return Stream.of(
                argumentSet("validUserOne", u.validUserOne()),
                argumentSet("validUserTwo", u.validUserTwo()),
                argumentSet("minLengthUser (3)", u.minLengthUser()),
                argumentSet("maxLengthUser (30)", u.maxLengthUser()));
    }

    public static Stream<Arguments> twinsOfUserOne() {
        return buildUsers().twinsOfUserOne().entrySet().stream()
                .map(entry -> argumentSet(entry.getKey(), entry.getValue()));
    }

    public static Stream<Arguments> invalidUsers() {
        return buildUsers().invalidUsers().entrySet().stream()
                .map(entry -> argumentSet(entry.getKey(), entry.getValue()));
    }

    public static Stream<Arguments> reservedUsernames() {
        return Stream.of(
                argumentSet("admin (a reserved word on its own)", "admin"),
                argumentSet("the_admin_01 (a reserved word between underscores)", "the_admin_01"),
                argumentSet("admin123 (a reserved word as a prefix)", "admin123"),
                argumentSet("realadmin (a reserved word as a suffix)", "realadmin"),
                argumentSet("adminbob (a reserved word as a prefix)", "adminbob"),
                argumentSet("adm1n (1 as a lookalike for i)", "adm1n"),
                argumentSet("0wner (0 as a lookalike for o)", "0wner"),
                argumentSet("a_d_m_i_n (spelled out one letter at a time)", "a_d_m_i_n"),
                argumentSet("staff_member (a reserved word as its own word)", "staff_member"),
                argumentSet("studentfinancetracker (the app's name)", "studentfinancetracker"));
    }

    public static Stream<Arguments> allowedUsernames() {
        return Stream.of(
                argumentSet("badminton_fan (a reserved word only inside a word)", "badminton_fan"),
                argumentSet("sansarone (an ordinary name)", "sansarone"),
                argumentSet("normal_user_42 (an ordinary name with digits)", "normal_user_42"));
    }

    public static Stream<Arguments> acceptedFalsePositives() {
        return Stream.of(
                argumentSet("staffordshire (starts with staff)", "staffordshire"),
                argumentSet("landowner (ends with owner)", "landowner"));
    }

    public static Stream<Arguments> nonActiveUsers() {
        Users u = buildUsers();
        return Stream.of(
                argumentSet("suspendedUser", u.suspendedUser()),
                argumentSet("bannedUser", u.bannedUser()));
    }

}
