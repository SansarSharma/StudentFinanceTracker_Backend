package com.studentfinancetracker.adminService.Service;

import com.studentfinancetracker.adminService.Client.Event.EventClient;
import com.studentfinancetracker.adminService.Client.User.UserClient;
import com.studentfinancetracker.adminService.Client.User.UserData;
import com.studentfinancetracker.adminService.Enums.AccountState;
import com.studentfinancetracker.adminService.Exception.*;
import com.studentfinancetracker.adminService.Model.Admin;
import com.studentfinancetracker.adminService.Repository.AdminRepository;
import com.studentfinancetracker.adminService.TestData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.client.ResourceAccessException;

import java.util.Optional;

import static com.studentfinancetracker.adminService.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/**
 * Tests AdminService with its repository, password encoder and both clients mocked: registering and
 * verifying admins, moderating users, the admin lifecycle (create, change password, delete) and the
 * acting-admin check that every admin write runs first.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - An admin token stays valid for up to an hour after the admin is deleted, because admin tokens
 *     are not checked against the database on every request. DeletedActingAdmin plays admin_two
 *     after admin_two was deleted: every write must answer 401 before doing any other work.
 *   - The last-admin guard is tested on its own, although it cannot trigger while self-deletion is
 *     forbidden.
 *   - dummyHash_isAValidBcryptHash_withTheRealEncoder uses a real BCryptPasswordEncoder, so a
 *     malformed dummy hash, which would let a caller tell unknown usernames apart by response time,
 *     fails the build.
 *   - A deleted account cannot be moderated: userService answers 409 and nothing is audited. No
 *     admin action sets DELETED, so moderateAs refuses it.
 */
@ExtendWith(MockitoExtension.class)
class AdminServiceTest {

    @Mock
    private AdminRepository adminRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private UserClient userClient;

    @Mock
    private EventClient eventClient;

    private AdminService adminService;
    private TestData.Admins admins;
    private TestData.Users users;

    @BeforeEach
    void setUp() {
        TestData.createAdminData();
        admins = TestData.getAdminData().admins();
        users = TestData.getAdminData().users();

        when(passwordEncoder.encode("sft-dummy-admin")).thenReturn(DUMMY_HASH);
        adminService = new AdminService(adminRepository, passwordEncoder, userClient, eventClient);
    }

    private void stubSuccessfulRegister(String normalizedUsername) {
        when(adminRepository.existsByUsername(normalizedUsername)).thenReturn(false);
        when(passwordEncoder.encode(RAW_PASSWORD)).thenReturn(NEW_HASH);
        when(adminRepository.save(any(Admin.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private void verifyNoAuditRecorded() {
        verify(eventClient, never()).record(anyString(), any(), any(), anyString());
    }

    private void actingAdminStillExists(Long adminId) {
        when(adminRepository.existsById(adminId)).thenReturn(true);
    }

    private void actingAdminWasDeleted(Long adminId) {
        when(adminRepository.existsById(adminId)).thenReturn(false);
    }

    private UserData moderateAs(Long actingAdminId, AccountState target, Long userId) {
        return switch (target) {
            case SUSPENDED -> adminService.suspendUser(userId, actingAdminId);
            case BANNED -> adminService.banUser(userId, actingAdminId);
            case ACTIVE -> adminService.restoreUser(userId, actingAdminId);
            case DELETED -> throw new IllegalArgumentException("No admin action sets DELETED");
        };
    }

    @Nested
    class Register {

        @Test
        void validAdmin_isSaved_withAHashNotThePlainPassword() {
            String username = admins.adminOne().getUsername();
            stubSuccessfulRegister(username);

            Admin result = adminService.register(username, RAW_PASSWORD);

            ArgumentCaptor<Admin> saved = ArgumentCaptor.forClass(Admin.class);
            verify(adminRepository, times(1)).save(saved.capture());
            assertThat(saved.getValue().getUsername()).isEqualTo(username);
            assertThat(saved.getValue().getPasswordHash()).isEqualTo(NEW_HASH).isNotEqualTo(RAW_PASSWORD);
            assertThat(result).isSameAs(saved.getValue());
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.adminService.TestData#twinsOfAdminOne")
        void messyInputOfAdminOne_isStoredAsAdminOne(Admin twin) {
            String canonical = admins.adminOne().getUsername();
            stubSuccessfulRegister(canonical);

            assertThat(adminService.register(twin.getUsername(), RAW_PASSWORD).getUsername()).isEqualTo(canonical);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.adminService.TestData#invalidAdmins")
        void invalidUsername_isRejected_beforeAnyRepositoryWork(Admin invalid) {
            assertThatThrownBy(() -> adminService.register(invalid.getUsername(), RAW_PASSWORD))
                    .isInstanceOf(InvalidUsernameException.class);

            verifyNoInteractions(adminRepository);
        }

        @Test
        void passwordOver72Bytes_isRejected_evenThoughItIsUnder72Characters() {
            assertThatThrownBy(() -> adminService.register(admins.adminOne().getUsername(), PASSWORD_OVER_72_BYTES))
                    .isInstanceOf(PasswordTooLongException.class);

            verifyNoInteractions(adminRepository);
        }

        @Test
        void passwordOfExactly72Bytes_isAccepted() {
            String username = admins.adminOne().getUsername();
            when(adminRepository.existsByUsername(username)).thenReturn(false);
            when(passwordEncoder.encode(PASSWORD_OF_72_BYTES)).thenReturn(NEW_HASH);
            when(adminRepository.save(any(Admin.class))).thenAnswer(invocation -> invocation.getArgument(0));

            adminService.register(username, PASSWORD_OF_72_BYTES);

            verify(adminRepository, times(1)).save(any(Admin.class));
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.adminService.TestData#twinsOfAdminOne")
        void takenUsername_inAnyCase_isRejected_andNothingSaved(Admin twin) {
            when(adminRepository.existsByUsername(admins.adminOne().getUsername())).thenReturn(true);

            assertThatThrownBy(() -> adminService.register(twin.getUsername(), RAW_PASSWORD))
                    .isInstanceOf(AdminUsernameAlreadyTakenException.class);

            verify(adminRepository, never()).save(any());
        }
    }

    @Nested
    @Tag("authz")
    class VerifyCredentials {

        @Test
        void correctPassword_returnsTheAdmin() {
            Admin one = admins.adminOne();
            when(adminRepository.findByUsername(one.getUsername())).thenReturn(Optional.of(one));
            when(passwordEncoder.matches(RAW_PASSWORD, one.getPasswordHash())).thenReturn(true);

            assertThat(adminService.verifyCredentials(one.getUsername(), RAW_PASSWORD)).isSameAs(one);
            verify(passwordEncoder, never()).matches(anyString(), eq(DUMMY_HASH));
        }

        @Test
        void wrongPassword_throwsInvalidCredentials() {
            Admin one = admins.adminOne();
            when(adminRepository.findByUsername(one.getUsername())).thenReturn(Optional.of(one));
            when(passwordEncoder.matches(WRONG_PASSWORD, one.getPasswordHash())).thenReturn(false);

            assertThatThrownBy(() -> adminService.verifyCredentials(one.getUsername(), WRONG_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);
        }

        @Test
        void unknownAdmin_stillRunsExactlyOneHashCheck_againstTheDummy() {
            when(adminRepository.findByUsername("ghost_admin")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> adminService.verifyCredentials("ghost_admin", RAW_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);

            verify(passwordEncoder, times(1)).matches(RAW_PASSWORD, DUMMY_HASH);
        }

        @Test
        void unknownAdmin_andWrongPassword_areIndistinguishable() {
            Admin one = admins.adminOne();
            when(adminRepository.findByUsername("ghost_admin")).thenReturn(Optional.empty());
            when(adminRepository.findByUsername(one.getUsername())).thenReturn(Optional.of(one));
            when(passwordEncoder.matches(RAW_PASSWORD, DUMMY_HASH)).thenReturn(false);
            when(passwordEncoder.matches(WRONG_PASSWORD, one.getPasswordHash())).thenReturn(false);

            Throwable unknown = catchThrowable(() -> adminService.verifyCredentials("ghost_admin", RAW_PASSWORD));
            Throwable wrong = catchThrowable(() -> adminService.verifyCredentials(one.getUsername(), WRONG_PASSWORD));

            assertThat(unknown).isInstanceOf(InvalidCredentialsException.class);
            assertThat(wrong).isInstanceOf(InvalidCredentialsException.class);
            assertThat(unknown.getMessage()).isEqualTo(wrong.getMessage());
        }

        @Test
        void dummyHash_isComputedOnceAtConstruction_notPerRequest() {
            when(adminRepository.findByUsername("ghost_admin")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> adminService.verifyCredentials("ghost_admin", RAW_PASSWORD));
            assertThatThrownBy(() -> adminService.verifyCredentials("ghost_admin", RAW_PASSWORD));

            verify(passwordEncoder, times(1)).encode("sft-dummy-admin");
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.adminService.TestData#twinsOfAdminOne")
        void twinOfAdminOne_logsInAsAdminOne(Admin twin) {
            Admin one = admins.adminOne();
            when(adminRepository.findByUsername(one.getUsername())).thenReturn(Optional.of(one));
            when(passwordEncoder.matches(RAW_PASSWORD, one.getPasswordHash())).thenReturn(true);

            assertThat(adminService.verifyCredentials(twin.getUsername(), RAW_PASSWORD)).isSameAs(one);
        }

        @Test
        void nullUsername_failsLikeAnUnknownAdmin_notWithACrash() {
            assertThatThrownBy(() -> adminService.verifyCredentials(null, RAW_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);

            verify(passwordEncoder, times(1)).matches(RAW_PASSWORD, DUMMY_HASH);
        }

        @Test
        void dummyHash_isAValidBcryptHash_withTheRealEncoder() {
            String bcryptCost10 = "\\$2[aby]\\$10\\$[./A-Za-z0-9]{53}";
            PasswordEncoder realEncoder = spy(new BCryptPasswordEncoder());
            AdminService realService = new AdminService(adminRepository, realEncoder, userClient, eventClient);
            when(adminRepository.findByUsername("ghost_admin")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> realService.verifyCredentials("ghost_admin", RAW_PASSWORD))
                    .isInstanceOf(InvalidCredentialsException.class);

            ArgumentCaptor<String> hashUsed = ArgumentCaptor.forClass(String.class);
            verify(realEncoder, times(1)).matches(eq(RAW_PASSWORD), hashUsed.capture());
            assertThat(hashUsed.getValue()).matches(bcryptCost10);
        }
    }

    @Nested
    @Tag("authz")
    class Moderation {

        private UserData moderate(AccountState target, Long userId) {
            return moderateAs(ADMIN_ONE_ID, target, userId);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.adminService.TestData#moderationActions")
        void action_setsTheState_thenRecordsWhoActed(AccountState target, String eventType, String action) {
            UserData sansarOne = users.sansarOne();
            UserData afterwards = TestData.inState(sansarOne, target);
            actingAdminStillExists(ADMIN_ONE_ID);
            when(userClient.setState(sansarOne.userId(), target)).thenReturn(afterwards);

            UserData result = moderate(target, sansarOne.userId());

            assertThat(result).isEqualTo(afterwards);
            InOrder order = inOrder(adminRepository, userClient, eventClient);
            order.verify(adminRepository).existsById(ADMIN_ONE_ID);
            order.verify(userClient).setState(sansarOne.userId(), target);
            order.verify(eventClient).record(eventType, sansarOne.userId(), sansarOne.username(),
                    action + " by admin (adminId=" + ADMIN_ONE_ID + ")");
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.adminService.TestData#moderationActions")
        void unknownUser_isNotFound_andNothingIsAudited(AccountState target, String eventType, String action) {
            UserData unknown = users.unknownUser();
            actingAdminStillExists(ADMIN_ONE_ID);
            when(userClient.setState(unknown.userId(), target)).thenThrow(new UserNotFoundException(unknown.userId()));

            assertThatThrownBy(() -> moderate(target, unknown.userId())).isInstanceOf(UserNotFoundException.class);

            verifyNoAuditRecorded();
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.adminService.TestData#moderationActions")
        void deletedUser_is409_andNothingIsAudited(AccountState target, String eventType, String action) {
            UserData deleted = users.deletedUser();
            actingAdminStillExists(ADMIN_ONE_ID);
            when(userClient.setState(deleted.userId(), target)).thenThrow(new UserAccountDeletedException(deleted.userId()));

            assertThatThrownBy(() -> moderate(target, deleted.userId())).isInstanceOf(UserAccountDeletedException.class);

            verifyNoAuditRecorded();
        }

        @Test
        void userServiceUnreachable_errorPropagates_andNothingIsAudited() {
            UserData sansarOne = users.sansarOne();
            actingAdminStillExists(ADMIN_ONE_ID);
            when(userClient.setState(sansarOne.userId(), AccountState.BANNED)).thenThrow(new ResourceAccessException("down"));

            assertThatThrownBy(() -> adminService.banUser(sansarOne.userId(), ADMIN_ONE_ID))
                    .isInstanceOf(ResourceAccessException.class);

            verifyNoAuditRecorded();
        }
    }

    @Nested
    class Lifecycle {

        @Test
        void bootstrapSeed_createsTheAdmin_andAuditsIt_withNoUserId() {
            String username = admins.adminOne().getUsername();
            stubSuccessfulRegister(username);

            adminService.seedBootstrapAdmin(username, RAW_PASSWORD);

            InOrder order = inOrder(adminRepository, eventClient);
            order.verify(adminRepository).save(any(Admin.class));
            order.verify(eventClient).record(eq("ADMIN_CREATED"), isNull(), eq(username),
                    eq("admin account created at startup (bootstrap)"));
            verify(adminRepository, never()).existsById(anyLong());
        }

        @Test
        void createAdmin_isAudited_withTheCreatorsId() {
            String username = admins.adminTwo().getUsername();
            actingAdminStillExists(ADMIN_ONE_ID);
            stubSuccessfulRegister(username);

            adminService.createAdmin(username, RAW_PASSWORD, ADMIN_ONE_ID);

            verify(eventClient, times(1)).record(eq("ADMIN_CREATED"), isNull(), eq(username),
                    eq("admin account created by admin (adminId=" + ADMIN_ONE_ID + ")"));
        }

        @Test
        void createAdmin_rejected_isNeverAudited() {
            actingAdminStillExists(ADMIN_ONE_ID);
            when(adminRepository.existsByUsername(admins.adminTwo().getUsername())).thenReturn(true);

            assertThatThrownBy(() -> adminService.createAdmin(admins.adminTwo().getUsername(), RAW_PASSWORD, ADMIN_ONE_ID))
                    .isInstanceOf(AdminUsernameAlreadyTakenException.class);

            verifyNoAuditRecorded();
        }

        @Test
        void changePassword_correctCurrent_savesTheNewHash_andIsAudited() {
            Admin one = admins.adminOne();
            actingAdminStillExists(one.getId());
            when(adminRepository.findById(one.getId())).thenReturn(Optional.of(one));
            when(passwordEncoder.matches(RAW_PASSWORD, one.getPasswordHash())).thenReturn(true);
            when(passwordEncoder.encode(NEW_PASSWORD)).thenReturn(NEW_HASH);

            Admin result = adminService.changePassword(one.getId(), RAW_PASSWORD, NEW_PASSWORD);

            assertThat(result.getPasswordHash()).isEqualTo(NEW_HASH);
            verify(adminRepository, times(1)).save(one);
            verify(eventClient, times(1)).record(eq("ADMIN_PASSWORD_CHANGED"), isNull(), eq(one.getUsername()),
                    eq("admin password changed (adminId=" + one.getId() + ")"));
        }

        @Test
        void changePassword_wrongCurrent_changesNothing_andIsNotAudited() {
            Admin one = admins.adminOne();
            String originalHash = one.getPasswordHash();
            actingAdminStillExists(one.getId());
            when(adminRepository.findById(one.getId())).thenReturn(Optional.of(one));
            when(passwordEncoder.matches(WRONG_PASSWORD, originalHash)).thenReturn(false);

            assertThatThrownBy(() -> adminService.changePassword(one.getId(), WRONG_PASSWORD, NEW_PASSWORD))
                    .isInstanceOf(IncorrectCurrentPasswordException.class);

            assertThat(one.getPasswordHash()).isEqualTo(originalHash);
            verify(passwordEncoder, never()).encode(NEW_PASSWORD);
            verify(adminRepository, never()).save(any());
            verifyNoAuditRecorded();
        }

        @Test
        void changePassword_newPasswordOver72Bytes_isRejected_andNothingChanges() {
            Admin one = admins.adminOne();
            actingAdminStillExists(one.getId());
            when(adminRepository.findById(one.getId())).thenReturn(Optional.of(one));
            when(passwordEncoder.matches(RAW_PASSWORD, one.getPasswordHash())).thenReturn(true);

            assertThatThrownBy(() -> adminService.changePassword(one.getId(), RAW_PASSWORD, PASSWORD_OVER_72_BYTES))
                    .isInstanceOf(PasswordTooLongException.class);

            verify(adminRepository, never()).save(any());
            verifyNoAuditRecorded();
        }

        @Test
        void changePassword_unknownAdmin_isADeadSession_401_notA404() {
            actingAdminWasDeleted(MISSING_ADMIN_ID);

            assertThatThrownBy(() -> adminService.changePassword(MISSING_ADMIN_ID, RAW_PASSWORD, NEW_PASSWORD))
                    .isInstanceOf(ActingAdminNotFoundException.class);

            verify(adminRepository, never()).findById(anyLong());
            verifyNoAuditRecorded();
        }
    }

    @Nested
    @Tag("authz")
    class DeleteAdmin {

        @Test
        void adminOne_deletesAdminTwo_andItIsAudited() {
            Admin two = admins.adminTwo();
            actingAdminStillExists(ADMIN_ONE_ID);
            when(adminRepository.findById(two.getId())).thenReturn(Optional.of(two));
            when(adminRepository.count()).thenReturn(2L);

            Admin result = adminService.deleteAdmin(two.getId(), ADMIN_ONE_ID);

            assertThat(result).isSameAs(two);
            verify(adminRepository, times(1)).delete(two);
            verify(eventClient, times(1)).record(eq("ADMIN_DELETED"), isNull(), eq(two.getUsername()),
                    eq("admin account deleted by admin (adminId=" + ADMIN_ONE_ID + ")"));
        }

        @Test
        void selfDeletion_isRejected_beforeAnyAdminIsLoadedOrDeleted() {
            actingAdminStillExists(ADMIN_ONE_ID);

            assertThatThrownBy(() -> adminService.deleteAdmin(ADMIN_ONE_ID, ADMIN_ONE_ID))
                    .isInstanceOf(SelfDeletionNotAllowedException.class);

            verify(adminRepository, times(1)).existsById(ADMIN_ONE_ID);
            verifyNoMoreInteractions(adminRepository);
            verifyNoAuditRecorded();
        }

        @Test
        void selfDeletion_isDetectedByValue_evenForLargeIds() {
            Long target = Long.valueOf(LARGE_ADMIN_ID.longValue());
            Long actor = Long.valueOf(LARGE_ADMIN_ID.longValue());
            actingAdminStillExists(actor);

            assertThat(target).isNotSameAs(actor);
            assertThatThrownBy(() -> adminService.deleteAdmin(target, actor))
                    .isInstanceOf(SelfDeletionNotAllowedException.class);
        }

        @Test
        void unknownTarget_isNotFound_andNothingIsDeleted() {
            actingAdminStillExists(ADMIN_ONE_ID);
            when(adminRepository.findById(MISSING_ADMIN_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> adminService.deleteAdmin(MISSING_ADMIN_ID, ADMIN_ONE_ID))
                    .isInstanceOf(AdminNotFoundException.class);

            verify(adminRepository, never()).delete(any());
            verifyNoAuditRecorded();
        }

        @Test
        void lastRemainingAdmin_isNeverDeleted() {
            Admin two = admins.adminTwo();
            actingAdminStillExists(ADMIN_ONE_ID);
            when(adminRepository.findById(two.getId())).thenReturn(Optional.of(two));
            when(adminRepository.count()).thenReturn(1L);

            assertThatThrownBy(() -> adminService.deleteAdmin(two.getId(), ADMIN_ONE_ID))
                    .isInstanceOf(LastAdminException.class);

            verify(adminRepository, never()).delete(any());
            verify(adminRepository, never()).deleteById(anyLong());
            verifyNoAuditRecorded();
        }
    }

    @Nested
    @Tag("authz")
    class DeletedActingAdmin {

        private static final String GONE = "Your admin account no longer exists";

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.adminService.TestData#moderationActions")
        void cannotSuspendBanOrRestoreAnyone_andNothingReachesUserService(AccountState target, String eventType, String action) {
            actingAdminWasDeleted(ADMIN_TWO_ID);

            assertThatThrownBy(() -> moderateAs(ADMIN_TWO_ID, target, users.sansarOne().userId()))
                    .isInstanceOf(ActingAdminNotFoundException.class)
                    .hasMessage(GONE);

            verifyNoInteractions(userClient);
            verifyNoAuditRecorded();
        }

        @Test
        void cannotCreateAReplacementAdmin() {
            actingAdminWasDeleted(ADMIN_TWO_ID);

            assertThatThrownBy(() -> adminService.createAdmin("admin_three", RAW_PASSWORD, ADMIN_TWO_ID))
                    .isInstanceOf(ActingAdminNotFoundException.class)
                    .hasMessage(GONE);

            verify(adminRepository, never()).existsByUsername(anyString());
            verify(adminRepository, never()).save(any());
            verify(passwordEncoder, never()).encode(RAW_PASSWORD);
            verifyNoAuditRecorded();
        }

        @Test
        void cannotDeleteTheAdminWhoRemovedThem() {
            actingAdminWasDeleted(ADMIN_TWO_ID);

            assertThatThrownBy(() -> adminService.deleteAdmin(ADMIN_ONE_ID, ADMIN_TWO_ID))
                    .isInstanceOf(ActingAdminNotFoundException.class)
                    .hasMessage(GONE);

            verify(adminRepository, never()).findById(anyLong());
            verify(adminRepository, never()).delete(any());
            verify(adminRepository, never()).deleteById(anyLong());
            verifyNoAuditRecorded();
        }

        @Test
        void theCheckRunsBeforeAnythingElse_soADeadTokenLearnsNothingFromTheOtherErrors() {
            actingAdminWasDeleted(ADMIN_TWO_ID);

            assertThatThrownBy(() -> adminService.createAdmin("ad", RAW_PASSWORD, ADMIN_TWO_ID))
                    .isInstanceOf(ActingAdminNotFoundException.class);
            assertThatThrownBy(() -> adminService.createAdmin(admins.adminOne().getUsername(), PASSWORD_OVER_72_BYTES, ADMIN_TWO_ID))
                    .isInstanceOf(ActingAdminNotFoundException.class);
            assertThatThrownBy(() -> adminService.deleteAdmin(ADMIN_TWO_ID, ADMIN_TWO_ID))
                    .isInstanceOf(ActingAdminNotFoundException.class);
            assertThatThrownBy(() -> adminService.deleteAdmin(MISSING_ADMIN_ID, ADMIN_TWO_ID))
                    .isInstanceOf(ActingAdminNotFoundException.class);
            assertThatThrownBy(() -> adminService.changePassword(ADMIN_TWO_ID, WRONG_PASSWORD, NEW_PASSWORD))
                    .isInstanceOf(ActingAdminNotFoundException.class);
        }

        @Test
        void aMissingActingAdminId_failsClosed_withoutEvenALookup() {
            assertThatThrownBy(() -> adminService.createAdmin("admin_three", RAW_PASSWORD, null))
                    .isInstanceOf(ActingAdminNotFoundException.class);
            assertThatThrownBy(() -> adminService.deleteAdmin(ADMIN_ONE_ID, null))
                    .isInstanceOf(ActingAdminNotFoundException.class);
            assertThatThrownBy(() -> adminService.banUser(users.sansarOne().userId(), null))
                    .isInstanceOf(ActingAdminNotFoundException.class);
            assertThatThrownBy(() -> adminService.changePassword(null, RAW_PASSWORD, NEW_PASSWORD))
                    .isInstanceOf(ActingAdminNotFoundException.class);

            verifyNoInteractions(adminRepository, userClient);
            verifyNoAuditRecorded();
        }

        @Test
        void cannotChangeTheirPassword_401LikeEveryOtherWrite() {
            actingAdminWasDeleted(ADMIN_TWO_ID);

            assertThatThrownBy(() -> adminService.changePassword(ADMIN_TWO_ID, RAW_PASSWORD, NEW_PASSWORD))
                    .isInstanceOf(ActingAdminNotFoundException.class)
                    .hasMessage(GONE);

            verify(adminRepository, never()).findById(anyLong());
            verify(passwordEncoder, never()).matches(anyString(), anyString());
            verify(adminRepository, never()).save(any());
            verifyNoAuditRecorded();
        }

        @Test
        void changePassword_adminDeletedBetweenTheCheckAndTheRead_isStill401() {
            actingAdminStillExists(ADMIN_TWO_ID);
            when(adminRepository.findById(ADMIN_TWO_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> adminService.changePassword(ADMIN_TWO_ID, RAW_PASSWORD, NEW_PASSWORD))
                    .isInstanceOf(ActingAdminNotFoundException.class)
                    .hasMessage(GONE);

            verify(adminRepository, never()).save(any());
            verifyNoAuditRecorded();
        }
    }

}
