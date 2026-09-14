package com.studentfinancetracker.userService.Service;

import com.studentfinancetracker.userService.Enums.AccountState;
import com.studentfinancetracker.userService.Exception.AccountDeletedException;
import com.studentfinancetracker.userService.Exception.InvalidAccountStateException;
import com.studentfinancetracker.userService.Exception.InvalidCredentialsException;
import com.studentfinancetracker.userService.Exception.InvalidUsernameException;
import com.studentfinancetracker.userService.Exception.ReservedUsernameException;
import com.studentfinancetracker.userService.Exception.UserNotFoundException;
import com.studentfinancetracker.userService.Exception.UsernameAlreadyTakenException;
import com.studentfinancetracker.userService.Model.User;
import com.studentfinancetracker.userService.Repository.UserRepository;
import com.studentfinancetracker.userService.TestData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.util.Base64;
import java.util.Optional;

import static com.studentfinancetracker.userService.TestData.DUMMY_HASH;
import static com.studentfinancetracker.userService.TestData.NEW_HASH;
import static com.studentfinancetracker.userService.TestData.RAW_PASSWORD;
import static com.studentfinancetracker.userService.TestData.TOMBSTONE_HASH;
import static com.studentfinancetracker.userService.TestData.WRONG_PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Tests UserService against a mocked UserRepository and PasswordEncoder, and against the real
 * BCrypt encoder where the hash itself matters.
 *
 * Flow:
 *   1. Register: a valid user is saved ACTIVE with a hash, never the plain password; messy input is
 *      stored as the canonical name; an invalid username is refused before any repository work; a
 *      reserved name is refused after the format rule and before the uniqueness check, in any case,
 *      while an allowed name is stored as typed, never in its digit-mapped form; a name already
 *      taken is refused, including in another case; and a database constraint violation from two
 *      registrations racing propagates.
 *   2. VerifyCredentials: the right password returns the user without writing anything, and each
 *      user is checked against their own hash. An unknown user still runs exactly one hash check,
 *      against the dummy hash, so it cannot be told apart from a wrong password; the dummy hash is
 *      computed once, at construction. A null username fails like an unknown user. A twin of a
 *      username logs in as that user. A suspended or banned user with the right password is
 *      returned with its state, and with a wrong password fails like anyone else. A legacy username
 *      can still log in. verifyCredentials is not transactional.
 *   3. WithRealEncoder: the unknown-user path checks against a valid BCrypt hash, a registered
 *      password round-trips (the right one passes, a wrong one fails), and after a deletion the
 *      stored hash is a new valid BCrypt hash that the old password no longer matches.
 *   4. LookupAndAccountState: getById returns the user or a not-found error naming the id; listAll
 *      returns every user through the ordered query, never the unordered findAll; setAccountState
 *      saves every target state but DELETED, including a restore to ACTIVE, and never saves for an
 *      unknown user.
 *   5. AccountDeletion: checkPassword checks the given user's own hash and writes nothing;
 *      markDeleted writes the tombstone (state DELETED, same id, name 'deleted-<id>', a hash of
 *      random bytes) with the hash computed before the save, and does nothing to an account
 *      already deleted. Neither method is transactional. A deleted account cannot be moderated
 *      (409), DELETED cannot be set by moderation (400), the original username can be registered
 *      again, and a tombstone name can never be registered.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - The constructor encodes the dummy hash once, so setUp gives it a known value (DUMMY_HASH).
 *   - The unique index on username is what stops the second of two registrations that both passed
 *     the exists check.
 *   - userService only hands the account state to authenticationService, which turns a suspended or
 *     banned state into the 403.
 *   - verifyCredentials is not transactional because BCrypt deliberately takes around 100ms. Inside
 *     a transaction the pooled connection would be held for all of it, and a burst of logins, even
 *     wrong ones, would drain the pool for every other request. findByUsername runs in the
 *     repository's own read-only transaction.
 *   - WithRealEncoder guards against a malformed dummy hash, which would make an unknown username
 *     answer faster than a wrong password and so reveal which usernames exist. BCRYPT_COST_10
 *     matches a cost-10 BCrypt hash.
 *   - listAll must use the ordered query; an unordered read would shuffle the admin view between
 *     loads.
 *   - checkPassword and markDeleted are not transactional for the same reason as
 *     verifyCredentials: findById and save run in the repository's own short transactions, so no
 *     connection is held while BCrypt runs.
 *   - A tombstone name contains a hyphen, which the username rule refuses, so it can never collide
 *     with a registered name.
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    private UserService userService;
    private TestData.Users users;

    @BeforeEach
    void setUp() {
        TestData.createUsers();
        users = TestData.getUsers();

        when(passwordEncoder.encode("sft-dummy-user")).thenReturn(DUMMY_HASH);
        userService = new UserService(userRepository, passwordEncoder);
    }

    @Nested
    class Register {

        private void stubSuccessfulSave() {
            when(passwordEncoder.encode(RAW_PASSWORD)).thenReturn(NEW_HASH);
            when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        }

        private User theSavedUser() {
            ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
            verify(userRepository, times(1)).save(saved.capture());
            return saved.getValue();
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.userService.TestData#validNewUsers")
        void validUser_isSavedActive_withAHashNotThePlainPassword(User newUser) {
            when(userRepository.existsByUsername(newUser.getUsername())).thenReturn(false);
            stubSuccessfulSave();

            User result = userService.register(newUser.getUsername(), RAW_PASSWORD);

            User saved = theSavedUser();
            assertThat(saved.getUsername()).isEqualTo(newUser.getUsername());
            assertThat(saved.getPasswordHash()).isEqualTo(NEW_HASH).isNotEqualTo(RAW_PASSWORD);
            assertThat(saved.getAccountState()).isEqualTo(AccountState.ACTIVE);
            assertThat(result).isSameAs(saved);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.userService.TestData#twinsOfUserOne")
        void messyInputOfUserOne_isStoredAsUserOnesCanonicalName(User twin) {
            String canonical = users.validUserOne().getUsername();
            when(userRepository.existsByUsername(canonical)).thenReturn(false);
            stubSuccessfulSave();

            userService.register(twin.getUsername(), RAW_PASSWORD);

            verify(userRepository, times(1)).existsByUsername(canonical);
            assertThat(theSavedUser().getUsername()).isEqualTo(canonical);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.userService.TestData#invalidUsers")
        void invalidUser_isRejected_beforeAnyRepositoryWork(User invalid) {
            assertThatThrownBy(() -> userService.register(invalid.getUsername(), RAW_PASSWORD))
                    .isInstanceOf(InvalidUsernameException.class);

            verifyNoInteractions(userRepository);
            verify(passwordEncoder, never()).encode(RAW_PASSWORD);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.userService.TestData#reservedUsernames")
        void reservedName_isRefused_beforeTheUniquenessCheck(String username) {
            assertThatThrownBy(() -> userService.register(username, RAW_PASSWORD))
                    .isInstanceOf(ReservedUsernameException.class)
                    .hasMessage("That username is reserved.");

            verifyNoInteractions(userRepository);
            verify(passwordEncoder, never()).encode(RAW_PASSWORD);
        }

        @Test
        void reservedName_typedInAnotherCase_isRefusedAfterNormalizing() {
            assertThatThrownBy(() -> userService.register("  The_Admin_01 ", RAW_PASSWORD))
                    .isInstanceOf(ReservedUsernameException.class);

            verifyNoInteractions(userRepository);
        }

        @Test
        void reservedNameThatBreaksTheFormatRule_getsTheFormatError_notTheReservedOne() {
            assertThatThrownBy(() -> userService.register("admin!", RAW_PASSWORD))
                    .isInstanceOf(InvalidUsernameException.class);

            verifyNoInteractions(userRepository);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.userService.TestData#allowedUsernames")
        void allowedName_isStoredAsTyped_neverInItsMappedForm(String username) {
            when(userRepository.existsByUsername(username)).thenReturn(false);
            stubSuccessfulSave();

            userService.register(username, RAW_PASSWORD);

            assertThat(theSavedUser().getUsername()).isEqualTo(username);
        }

        @Test
        void existingUserOne_cannotRegisterAgain() {
            User one = users.validUserOne();
            when(userRepository.existsByUsername(one.getUsername())).thenReturn(true);

            assertThatThrownBy(() -> userService.register(one.getUsername(), RAW_PASSWORD))
                    .isInstanceOf(UsernameAlreadyTakenException.class);

            verify(userRepository, never()).save(any());
            verify(passwordEncoder, never()).encode(RAW_PASSWORD);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.userService.TestData#twinsOfUserOne")
        void twinOfExistingUserOne_isAlsoRejected_usernamesAreCaseInsensitive(User twin) {
            when(userRepository.existsByUsername(users.validUserOne().getUsername())).thenReturn(true);

            assertThatThrownBy(() -> userService.register(twin.getUsername(), RAW_PASSWORD))
                    .isInstanceOf(UsernameAlreadyTakenException.class);

            verify(userRepository, never()).save(any());
        }

        @Test
        void concurrentDuplicate_databaseConstraintViolation_propagates() {
            User two = users.validUserTwo();
            when(userRepository.existsByUsername(two.getUsername())).thenReturn(false);
            when(passwordEncoder.encode(RAW_PASSWORD)).thenReturn(NEW_HASH);
            when(userRepository.save(any(User.class))).thenThrow(new DataIntegrityViolationException("uq_users_username"));

            assertThatThrownBy(() -> userService.register(two.getUsername(), RAW_PASSWORD))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @Nested
    @Tag("authz")
    class VerifyCredentials {

        @Test
        void correctPassword_returnsTheUser_withoutWritingAnything() {
            User one = users.validUserOne();
            when(userRepository.findByUsername(one.getUsername())).thenReturn(Optional.of(one));
            when(passwordEncoder.matches(RAW_PASSWORD, one.getPasswordHash())).thenReturn(true);

            User result = userService.verifyCredentials(one.getUsername(), RAW_PASSWORD);

            assertThat(result).isSameAs(one);
            verify(passwordEncoder, times(1)).matches(RAW_PASSWORD, one.getPasswordHash());
            verify(passwordEncoder, never()).matches(anyString(), eq(DUMMY_HASH));
            verify(userRepository, never()).save(any());
        }

        @Test
        void wrongPassword_throwsInvalidCredentials() {
            User one = users.validUserOne();
            when(userRepository.findByUsername(one.getUsername())).thenReturn(Optional.of(one));
            when(passwordEncoder.matches(WRONG_PASSWORD, one.getPasswordHash())).thenReturn(false);

            assertThatThrownBy(() -> userService.verifyCredentials(one.getUsername(), WRONG_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);

            verify(passwordEncoder, never()).matches(anyString(), eq(DUMMY_HASH));
        }

        @Test
        void eachUser_isCheckedAgainstTheirOwnHash_notAnotherUsers() {
            User one = users.validUserOne();
            User two = users.validUserTwo();
            when(userRepository.findByUsername(two.getUsername())).thenReturn(Optional.of(two));
            when(passwordEncoder.matches(RAW_PASSWORD, two.getPasswordHash())).thenReturn(true);

            assertThat(userService.verifyCredentials(two.getUsername(), RAW_PASSWORD)).isSameAs(two);

            verify(passwordEncoder, never()).matches(RAW_PASSWORD, one.getPasswordHash());
        }

        @Test
        void unknownUser_stillRunsExactlyOneHashCheck_againstTheDummy() {
            User unknown = users.unknownUser();
            when(userRepository.findByUsername(unknown.getUsername())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.verifyCredentials(unknown.getUsername(), RAW_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);

            verify(passwordEncoder, times(1)).matches(RAW_PASSWORD, DUMMY_HASH);
        }

        @Test
        void unknownUser_andWrongPassword_areIndistinguishable() {
            User unknown = users.unknownUser();
            User one = users.validUserOne();
            when(userRepository.findByUsername(unknown.getUsername())).thenReturn(Optional.empty());
            when(userRepository.findByUsername(one.getUsername())).thenReturn(Optional.of(one));
            when(passwordEncoder.matches(RAW_PASSWORD, DUMMY_HASH)).thenReturn(false);
            when(passwordEncoder.matches(WRONG_PASSWORD, one.getPasswordHash())).thenReturn(false);

            Throwable unknownResult = catchThrowable(() -> userService.verifyCredentials(unknown.getUsername(), RAW_PASSWORD));
            Throwable wrongResult = catchThrowable(() -> userService.verifyCredentials(one.getUsername(), WRONG_PASSWORD));

            assertThat(unknownResult).isInstanceOf(InvalidCredentialsException.class);
            assertThat(wrongResult).isInstanceOf(InvalidCredentialsException.class);
            assertThat(unknownResult.getMessage()).isEqualTo(wrongResult.getMessage());
        }

        @Test
        void dummyHash_isComputedOnceAtConstruction_notPerRequest() {
            User unknown = users.unknownUser();
            when(userRepository.findByUsername(unknown.getUsername())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.verifyCredentials(unknown.getUsername(), RAW_PASSWORD));
            assertThatThrownBy(() -> userService.verifyCredentials(unknown.getUsername(), RAW_PASSWORD));

            verify(passwordEncoder, times(1)).encode("sft-dummy-user");
            verify(passwordEncoder, times(2)).matches(RAW_PASSWORD, DUMMY_HASH);
        }

        @Test
        void nullUsername_failsLikeAnUnknownUser_notWithACrash() {
            User nullNamed = users.invalidUsers().get("null");

            assertThatThrownBy(() -> userService.verifyCredentials(nullNamed.getUsername(), RAW_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);

            verify(passwordEncoder, times(1)).matches(RAW_PASSWORD, DUMMY_HASH);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.userService.TestData#twinsOfUserOne")
        void twinOfUserOne_logsInAsUserOne(User twin) {
            User one = users.validUserOne();
            when(userRepository.findByUsername(one.getUsername())).thenReturn(Optional.of(one));
            when(passwordEncoder.matches(RAW_PASSWORD, one.getPasswordHash())).thenReturn(true);

            assertThat(userService.verifyCredentials(twin.getUsername(), RAW_PASSWORD)).isSameAs(one);

            verify(userRepository, times(1)).findByUsername(one.getUsername());
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.userService.TestData#nonActiveUsers")
        void nonActiveUser_withCorrectPassword_isReturnedWithState_theLoginGateIsAuthsJob(User blocked) {
            when(userRepository.findByUsername(blocked.getUsername())).thenReturn(Optional.of(blocked));
            when(passwordEncoder.matches(RAW_PASSWORD, blocked.getPasswordHash())).thenReturn(true);

            User result = userService.verifyCredentials(blocked.getUsername(), RAW_PASSWORD);

            assertThat(result.getAccountState()).isEqualTo(blocked.getAccountState()).isNotEqualTo(AccountState.ACTIVE);
        }

        @Test
        void bannedUser_withWrongPassword_failsLikeAnyoneElse_soTheBanIsNotRevealed() {
            User banned = users.bannedUser();
            when(userRepository.findByUsername(banned.getUsername())).thenReturn(Optional.of(banned));
            when(passwordEncoder.matches(WRONG_PASSWORD, banned.getPasswordHash())).thenReturn(false);

            assertThatThrownBy(() -> userService.verifyCredentials(banned.getUsername(), WRONG_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);
        }

        @Test
        void legacyUser_outsideTheNewRule_canStillLogIn() {
            User legacy = users.legacyUser();
            when(userRepository.findByUsername(legacy.getUsername())).thenReturn(Optional.of(legacy));
            when(passwordEncoder.matches(RAW_PASSWORD, legacy.getPasswordHash())).thenReturn(true);

            assertThat(userService.verifyCredentials(legacy.getUsername(), RAW_PASSWORD)).isSameAs(legacy);
        }

        @Test
        void verifyCredentials_isNotTransactional_soNoDatabaseConnectionIsHeldDuringTheHashCheck() throws Exception {
            Method verify = UserService.class.getMethod("verifyCredentials", String.class, String.class);

            assertThat(verify.isAnnotationPresent(Transactional.class)).isFalse();
            assertThat(UserService.class.isAnnotationPresent(Transactional.class)).isFalse();
        }
    }

    @Nested
    @Tag("authz")
    class WithRealEncoder {

        private static final String BCRYPT_COST_10 = "\\$2[aby]\\$10\\$[./A-Za-z0-9]{53}";

        private PasswordEncoder realEncoder;
        private UserService realService;

        @BeforeEach
        void setUpRealEncoder() {
            realEncoder = spy(new BCryptPasswordEncoder());
            realService = new UserService(userRepository, realEncoder);
        }

        @Test
        void unknownUserPath_checksAgainstAValidBcryptHash() {
            User unknown = users.unknownUser();
            when(userRepository.findByUsername(unknown.getUsername())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> realService.verifyCredentials(unknown.getUsername(), RAW_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);

            ArgumentCaptor<String> hashUsed = ArgumentCaptor.forClass(String.class);
            verify(realEncoder, times(1)).matches(eq(RAW_PASSWORD), hashUsed.capture());
            assertThat(hashUsed.getValue()).matches(BCRYPT_COST_10);
        }

        @Test
        void registeredPassword_roundTrips_correctPasses_wrongFails() {
            User one = users.validUserOne();
            when(userRepository.existsByUsername(one.getUsername())).thenReturn(false);
            when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

            User saved = realService.register(one.getUsername(), RAW_PASSWORD);
            when(userRepository.findByUsername(one.getUsername())).thenReturn(Optional.of(saved));

            assertThat(saved.getPasswordHash()).matches(BCRYPT_COST_10).doesNotContain(RAW_PASSWORD);
            assertThat(realService.verifyCredentials(one.getUsername(), RAW_PASSWORD)).isSameAs(saved);
            assertThatThrownBy(() -> realService.verifyCredentials(one.getUsername(), WRONG_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);
        }

        @Test
        void afterDeletion_theStoredHashIsANewBcryptHash_andTheOldPasswordNoLongerMatches() {
            User one = users.validUserOne();
            ReflectionTestUtils.setField(one, "passwordHash", realEncoder.encode(RAW_PASSWORD));
            String oldHash = one.getPasswordHash();
            when(userRepository.findById(one.getId())).thenReturn(Optional.of(one));
            when(userRepository.save(one)).thenReturn(one);

            realService.markDeleted(one.getId());

            assertThat(one.getPasswordHash()).matches(BCRYPT_COST_10).isNotEqualTo(oldHash);
            assertThatThrownBy(() -> realService.checkPassword(one.getId(), RAW_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);
        }
    }

    @Nested
    class LookupAndAccountState {

        @Test
        void getById_existingUser_returnsThatUser() {
            User one = users.validUserOne();
            when(userRepository.findById(one.getId())).thenReturn(Optional.of(one));

            assertThat(userService.getById(one.getId())).isSameAs(one);
        }

        @Test
        void getById_unknownUser_throwsNotFound_namingTheId() {
            User unknown = users.unknownUser();
            when(userRepository.findById(unknown.getId())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.getById(unknown.getId()))
                    .isInstanceOf(UserNotFoundException.class)
                    .hasMessageContaining(String.valueOf(unknown.getId()));
        }

        @Test
        void listAll_returnsEverySavedUser_inTheOrderTheQueryReturns_viaTheOrderedQuery() {
            when(userRepository.findAllByOrderByIdAsc()).thenReturn(users.savedUsers());

            assertThat(userService.listAll()).containsExactlyElementsOf(users.savedUsers());

            verify(userRepository, times(1)).findAllByOrderByIdAsc();
            verify(userRepository, never()).findAll();
        }

        @ParameterizedTest
        @EnumSource(value = AccountState.class, names = "DELETED", mode = EnumSource.Mode.EXCLUDE)
        void setAccountState_onBannedUser_savesEveryTarget_includingRestoreToActive(AccountState target) {
            User banned = users.bannedUser();
            when(userRepository.findById(banned.getId())).thenReturn(Optional.of(banned));
            when(userRepository.save(banned)).thenReturn(banned);

            User result = userService.setAccountState(banned.getId(), target);

            assertThat(result.getAccountState()).isEqualTo(target);
            verify(userRepository, times(1)).save(banned);
        }

        @Test
        void setAccountState_unknownUser_throwsNotFound_andNeverSaves() {
            User unknown = users.unknownUser();
            when(userRepository.findById(unknown.getId())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.setAccountState(unknown.getId(), AccountState.BANNED))
                    .isInstanceOf(UserNotFoundException.class);

            verify(userRepository, never()).save(any());
        }
    }

    @Nested
    @Tag("authz")
    class AccountDeletion {

        private void stored(User user) {
            when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        }

        private void stubTombstoneHash() {
            when(passwordEncoder.encode(anyString())).thenReturn(TOMBSTONE_HASH);
        }

        @Test
        void checkPassword_correctPassword_returnsTheUser_withoutWritingAnything() {
            User one = users.validUserOne();
            stored(one);
            when(passwordEncoder.matches(RAW_PASSWORD, one.getPasswordHash())).thenReturn(true);

            assertThat(userService.checkPassword(one.getId(), RAW_PASSWORD)).isSameAs(one);

            verify(userRepository, never()).save(any());
        }

        @Test
        void checkPassword_wrongPassword_throwsInvalidCredentials() {
            User one = users.validUserOne();
            stored(one);
            when(passwordEncoder.matches(WRONG_PASSWORD, one.getPasswordHash())).thenReturn(false);

            assertThatThrownBy(() -> userService.checkPassword(one.getId(), WRONG_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);

            verify(userRepository, never()).save(any());
        }

        @Test
        void checkPassword_usesThatUsersOwnHash_notAnotherUsers() {
            User one = users.validUserOne();
            User two = users.validUserTwo();
            stored(one);
            when(passwordEncoder.matches(RAW_PASSWORD, one.getPasswordHash())).thenReturn(false);

            assertThatThrownBy(() -> userService.checkPassword(one.getId(), RAW_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);

            verify(passwordEncoder, never()).matches(RAW_PASSWORD, two.getPasswordHash());
        }

        @Test
        void checkPassword_unknownUser_isNotFound_andNoHashIsChecked() {
            User unknown = users.unknownUser();
            when(userRepository.findById(unknown.getId())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.checkPassword(unknown.getId(), RAW_PASSWORD))
                    .isInstanceOf(UserNotFoundException.class);

            verify(passwordEncoder, never()).matches(anyString(), anyString());
        }

        @Test
        void checkPassword_onADeletedAccount_failsLikeAWrongPassword() {
            User deleted = users.deletedUser();
            stored(deleted);
            when(passwordEncoder.matches(RAW_PASSWORD, deleted.getPasswordHash())).thenReturn(false);

            assertThatThrownBy(() -> userService.checkPassword(deleted.getId(), RAW_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);
        }

        @Test
        void markDeleted_writesTheTombstone_keepingTheIdAndCreatedAt() {
            User one = users.validUserOne();
            Long id = one.getId();
            String oldHash = one.getPasswordHash();
            stored(one);
            stubTombstoneHash();
            when(userRepository.save(one)).thenReturn(one);

            User result = userService.markDeleted(id);

            assertThat(result.getId()).isEqualTo(id);
            assertThat(result.getAccountState()).isEqualTo(AccountState.DELETED);
            assertThat(result.getUsername()).isEqualTo("deleted-" + id);
            assertThat(result.getPasswordHash()).isEqualTo(TOMBSTONE_HASH).isNotEqualTo(oldHash);
            assertThat(result.getCreatedAt()).isEqualTo(TestData.CREATED_AT);
            verify(userRepository, times(1)).save(one);
        }

        @Test
        void markDeleted_hashesFreshRandomBytes_neverTheOldHashOrAnythingGuessable() {
            User one = users.validUserOne();
            User two = users.validUserTwo();
            String oneOldHash = one.getPasswordHash();
            stored(one);
            stored(two);
            stubTombstoneHash();
            when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

            userService.markDeleted(one.getId());
            userService.markDeleted(two.getId());

            ArgumentCaptor<String> secrets = ArgumentCaptor.forClass(String.class);
            verify(passwordEncoder, times(3)).encode(secrets.capture());
            String first = secrets.getAllValues().get(1);
            String second = secrets.getAllValues().get(2);
            assertThat(Base64.getDecoder().decode(first)).hasSize(32);
            assertThat(first).isNotEqualTo(second).isNotEqualTo(oneOldHash).doesNotContain("sansarone");
        }

        @Test
        void markDeleted_computesTheHashBeforeTheSave_soBcryptRunsOutsideTheWrite() {
            User one = users.validUserOne();
            stored(one);
            stubTombstoneHash();
            when(userRepository.save(one)).thenReturn(one);

            userService.markDeleted(one.getId());

            InOrder order = inOrder(userRepository, passwordEncoder);
            order.verify(userRepository).findById(one.getId());
            order.verify(passwordEncoder).encode(anyString());
            order.verify(userRepository).save(one);
        }

        @Test
        void markDeleted_onAnAccountAlreadyDeleted_changesNothing_soARetryIsSafe() {
            User deleted = users.deletedUser();
            String hashBefore = deleted.getPasswordHash();
            stored(deleted);

            User result = userService.markDeleted(deleted.getId());

            assertThat(result).isSameAs(deleted);
            assertThat(result.getUsername()).isEqualTo("deleted-16");
            assertThat(result.getPasswordHash()).isEqualTo(hashBefore);
            verify(userRepository, never()).save(any());
            verify(passwordEncoder, times(1)).encode(anyString());
        }

        @Test
        void markDeleted_unknownUser_isNotFound_andNothingIsSaved() {
            User unknown = users.unknownUser();
            when(userRepository.findById(unknown.getId())).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.markDeleted(unknown.getId())).isInstanceOf(UserNotFoundException.class);

            verify(userRepository, never()).save(any());
        }

        @Test
        void checkPasswordAndMarkDeleted_areNotTransactional_soNoConnectionIsHeldDuringBcrypt() throws Exception {
            Method checkPassword = UserService.class.getMethod("checkPassword", Long.class, String.class);
            Method markDeleted = UserService.class.getMethod("markDeleted", Long.class);

            assertThat(checkPassword.isAnnotationPresent(Transactional.class)).isFalse();
            assertThat(markDeleted.isAnnotationPresent(Transactional.class)).isFalse();
            assertThat(UserService.class.isAnnotationPresent(Transactional.class)).isFalse();
        }

        @ParameterizedTest
        @EnumSource(value = AccountState.class, names = "DELETED", mode = EnumSource.Mode.EXCLUDE)
        void setAccountState_onADeletedAccount_isRefusedWith409_forEveryTarget(AccountState target) {
            User deleted = users.deletedUser();
            stored(deleted);

            assertThatThrownBy(() -> userService.setAccountState(deleted.getId(), target))
                    .isInstanceOf(AccountDeletedException.class)
                    .hasMessage("Account is deleted");

            assertThat(deleted.getAccountState()).isEqualTo(AccountState.DELETED);
            verify(userRepository, never()).save(any());
        }

        @Test
        void setAccountState_toDeleted_isRefusedWith400_beforeTheUserIsEvenLookedUp() {
            User one = users.validUserOne();

            assertThatThrownBy(() -> userService.setAccountState(one.getId(), AccountState.DELETED))
                    .isInstanceOf(InvalidAccountStateException.class);

            verify(userRepository, never()).findById(any());
            verify(userRepository, never()).save(any());
            assertThat(one.getAccountState()).isEqualTo(AccountState.ACTIVE);
        }

        @Test
        void theOriginalUsername_canBeRegisteredAgain_afterTheDeletion() {
            User one = users.validUserOne();
            String original = one.getUsername();
            stored(one);
            stubTombstoneHash();
            when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
            when(userRepository.existsByUsername(anyString())).thenAnswer(invocation ->
                    users.savedUsers().stream().anyMatch(u -> u.getUsername().equals(invocation.getArgument(0))));

            userService.markDeleted(one.getId());
            User again = userService.register(original, RAW_PASSWORD);

            assertThat(again.getUsername()).isEqualTo(original);
            assertThat(again).isNotSameAs(one);
            assertThat(again.getAccountState()).isEqualTo(AccountState.ACTIVE);
        }

        @Test
        void aTombstoneName_canNeverBeRegistered_inAnyCase() {
            for (String tombstone : new String[]{"deleted-5", "Deleted-5", "  DELETED-16  "}) {
                assertThatThrownBy(() -> userService.register(tombstone, RAW_PASSWORD))
                        .as(tombstone)
                        .isInstanceOf(InvalidUsernameException.class);
            }

            verify(userRepository, never()).existsByUsername(anyString());
            verify(userRepository, never()).save(any());
        }
    }

}
