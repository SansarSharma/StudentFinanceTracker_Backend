package com.studentfinancetracker.worksheetService.Service;

import com.studentfinancetracker.worksheetService.Enums.WorksheetSource;
import com.studentfinancetracker.worksheetService.Enums.WorksheetStatus;
import com.studentfinancetracker.worksheetService.Exception.WorksheetNotFoundException;
import com.studentfinancetracker.worksheetService.Model.Worksheet;
import com.studentfinancetracker.worksheetService.Repository.WorksheetRepository;
import com.studentfinancetracker.worksheetService.TestData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;

import static com.studentfinancetracker.worksheetService.TestData.LARGE_OWNER_ID;
import static com.studentfinancetracker.worksheetService.TestData.NEW_NAME;
import static com.studentfinancetracker.worksheetService.TestData.SANSAR_ONE_ID;
import static com.studentfinancetracker.worksheetService.TestData.SANSAR_TWO_ID;
import static com.studentfinancetracker.worksheetService.TestData.USER_WITH_NO_WORKSHEETS_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/**
 * Tests WorksheetService against a mocked WorksheetRepository.
 *
 * Flow:
 *   1. Create: a new worksheet is owned by the caller and starts DRAFT and FRESH; the caller is
 *      always the owner; every source is recorded and the worksheet still starts DRAFT.
 *   2. Ownership: get, rename and delete. The owner reaches every worksheet they own, including a
 *      SAVED one; a worksheet that is not the caller's and a missing one are both 404, never 403,
 *      look identical and are never touched; ownership is symmetric; a null caller fails closed;
 *      and a large owner id is matched by value.
 *   3. Listing: the list uses the query scoped to the caller, never the unscoped findAll, keeps the
 *      creation order the query returns, and is empty for a user with no worksheets.
 *   4. InternalPath: getById and markSaved work on anyone's worksheet with no ownership check; a
 *      draft becomes SAVED and a saved one stays SAVED; a missing worksheet is a not-found error
 *      naming the id, and nothing is saved.
 *   5. PurgeByUser: one bulk delete scoped to the given user id, never another user's and never an
 *      unscoped delete; the count is returned, and zero rows is a success, so the purge can run
 *      twice. The query and its transaction are pinned on the annotations.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - stubLookup makes the repository find every worksheet except the missing one.
 *   - The not-found message names only the requested id, never anything about who owns it.
 *   - The internal path has no ownership check by design: the calling service, csvService for
 *     markSaved, has already checked ownership at its own entry point.
 *   - The purge relies on the database's ON DELETE CASCADE to remove the worksheets' transactions.
 *     These tests have no database, so the WHERE clause is checked on the @Query text.
 */
@ExtendWith(MockitoExtension.class)
class WorksheetServiceTest {

    @Mock
    private WorksheetRepository worksheetRepository;

    private WorksheetService worksheetService;
    private TestData.Worksheets worksheets;

    @BeforeEach
    void setUp() {
        TestData.createWorksheets();
        worksheets = TestData.getWorksheets();
        worksheetService = new WorksheetService(worksheetRepository);
    }

    private void stubLookup(Worksheet worksheet) {
        when(worksheetRepository.findById(worksheet.getId())).thenReturn(
                TestData.existsInRepository(worksheet) ? Optional.of(worksheet) : Optional.empty());
    }

    private Worksheet theSavedWorksheet() {
        ArgumentCaptor<Worksheet> saved = ArgumentCaptor.forClass(Worksheet.class);
        verify(worksheetRepository, times(1)).save(saved.capture());
        return saved.getValue();
    }

    @Nested
    class Create {

        @BeforeEach
        void saveReturnsWhatItWasGiven() {
            when(worksheetRepository.save(any(Worksheet.class))).thenAnswer(invocation -> invocation.getArgument(0));
        }

        @Test
        void freshWorksheet_isOwnedByTheCaller_andStartsDraftAndFresh() {
            Worksheet expected = worksheets.ownedWorksheet();

            Worksheet result = worksheetService.create(SANSAR_ONE_ID, expected.getName());

            Worksheet saved = theSavedWorksheet();
            assertThat(saved.getUserId()).isEqualTo(SANSAR_ONE_ID);
            assertThat(saved.getName()).isEqualTo(expected.getName());
            assertThat(saved.getStatus()).isEqualTo(WorksheetStatus.DRAFT);
            assertThat(saved.getSource()).isEqualTo(WorksheetSource.FRESH);
            assertThat(result).isSameAs(saved);
        }

        @Test
        void theCallerIsAlwaysTheOwner_sansarTwoCreatesSansarTwosWorksheet() {
            Worksheet expected = worksheets.otherUsersWorksheet();

            worksheetService.create(SANSAR_TWO_ID, expected.getName());

            assertThat(theSavedWorksheet().getUserId()).isEqualTo(SANSAR_TWO_ID);
        }

        @ParameterizedTest
        @EnumSource(WorksheetSource.class)
        void everySource_isRecorded_andTheWorksheetStillStartsDraft(WorksheetSource source) {
            Worksheet expected = worksheets.csvUploadWorksheet();

            worksheetService.create(SANSAR_ONE_ID, expected.getName(), source);

            Worksheet saved = theSavedWorksheet();
            assertThat(saved.getSource()).isEqualTo(source);
            assertThat(saved.getStatus()).isEqualTo(WorksheetStatus.DRAFT);
            assertThat(saved.getUserId()).isEqualTo(SANSAR_ONE_ID);
        }
    }

    @Nested
    @Tag("authz")
    class Ownership {

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.worksheetService.TestData#sansarOnesWorksheets")
        void owner_getsTheirOwnWorksheet(Worksheet own) {
            stubLookup(own);

            assertThat(worksheetService.getOwned(own.getId(), SANSAR_ONE_ID)).isSameAs(own);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.worksheetService.TestData#notYoursOrMissing")
        void notYoursOrMissing_isNotFound_neverForbidden(Worksheet unreachable) {
            stubLookup(unreachable);

            assertThatThrownBy(() -> worksheetService.getOwned(unreachable.getId(), SANSAR_ONE_ID))
                    .isInstanceOf(WorksheetNotFoundException.class)
                    .hasMessage("Worksheet not found: " + unreachable.getId());
        }

        @Test
        void notYours_andMissing_lookIdentical_soExistenceIsNotLeaked() {
            Worksheet sansarTwos = worksheets.otherUsersWorksheet();
            Worksheet missing = worksheets.missingWorksheet();
            stubLookup(sansarTwos);
            stubLookup(missing);

            Throwable notYours = catchThrowable(() -> worksheetService.getOwned(sansarTwos.getId(), SANSAR_ONE_ID));
            Throwable notThere = catchThrowable(() -> worksheetService.getOwned(missing.getId(), SANSAR_ONE_ID));

            assertThat(notYours).isExactlyInstanceOf(WorksheetNotFoundException.class);
            assertThat(notThere).isExactlyInstanceOf(WorksheetNotFoundException.class);
            assertThat(notYours.getMessage()).isEqualTo("Worksheet not found: " + sansarTwos.getId());
            assertThat(notThere.getMessage()).isEqualTo("Worksheet not found: " + missing.getId());
        }

        @Test
        void ownershipIsSymmetric_sansarTwoCannotReachSansarOnesWorksheet() {
            Worksheet sansarOnes = worksheets.ownedWorksheet();
            stubLookup(sansarOnes);

            assertThatThrownBy(() -> worksheetService.getOwned(sansarOnes.getId(), SANSAR_TWO_ID))
                    .isInstanceOf(WorksheetNotFoundException.class);
        }

        @Test
        void nullCaller_isRejected_failsClosed() {
            Worksheet sansarOnes = worksheets.ownedWorksheet();
            stubLookup(sansarOnes);

            assertThatThrownBy(() -> worksheetService.getOwned(sansarOnes.getId(), null))
                    .isInstanceOf(WorksheetNotFoundException.class);
        }

        @Test
        void largeOwnerId_isMatchedByValue_notByReference() {
            Worksheet large = worksheets.largeOwnerIdWorksheet();
            stubLookup(large);
            Long caller = Long.valueOf(LARGE_OWNER_ID.longValue());

            assertThat(caller).isNotSameAs(large.getUserId());
            assertThat(worksheetService.getOwned(large.getId(), caller)).isSameAs(large);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.worksheetService.TestData#sansarOnesWorksheets")
        void owner_canRenameTheirWorksheet_includingASavedOne(Worksheet own) {
            stubLookup(own);
            when(worksheetRepository.save(own)).thenReturn(own);

            Worksheet result = worksheetService.rename(own.getId(), NEW_NAME, SANSAR_ONE_ID);

            assertThat(result.getName()).isEqualTo(NEW_NAME);
            verify(worksheetRepository, times(1)).save(own);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.worksheetService.TestData#notYoursOrMissing")
        void notYoursOrMissing_cannotBeRenamed_andIsNeverTouched(Worksheet unreachable) {
            stubLookup(unreachable);
            String originalName = unreachable.getName();

            assertThatThrownBy(() -> worksheetService.rename(unreachable.getId(), NEW_NAME, SANSAR_ONE_ID))
                    .isInstanceOf(WorksheetNotFoundException.class);

            verify(worksheetRepository, never()).save(any());
            assertThat(unreachable.getName()).isEqualTo(originalName);
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.worksheetService.TestData#sansarOnesWorksheets")
        void owner_canDeleteTheirWorksheet(Worksheet own) {
            stubLookup(own);

            worksheetService.delete(own.getId(), SANSAR_ONE_ID);

            verify(worksheetRepository, times(1)).deleteById(own.getId());
        }

        @ParameterizedTest
        @MethodSource("com.studentfinancetracker.worksheetService.TestData#notYoursOrMissing")
        void notYoursOrMissing_cannotBeDeleted_andNothingIsDeleted(Worksheet unreachable) {
            stubLookup(unreachable);

            assertThatThrownBy(() -> worksheetService.delete(unreachable.getId(), SANSAR_ONE_ID))
                    .isInstanceOf(WorksheetNotFoundException.class);

            verify(worksheetRepository, never()).deleteById(anyLong());
            verify(worksheetRepository, never()).delete(any());
        }
    }

    @Nested
    @Tag("authz")
    class Listing {

        @Test
        void list_returnsOnlyTheCallersWorksheets_viaTheScopedQuery() {
            when(worksheetRepository.findByUserIdOrderByIdAsc(SANSAR_ONE_ID)).thenReturn(worksheets.sansarOnesWorksheets());

            List<Worksheet> result = worksheetService.listByUser(SANSAR_ONE_ID);

            assertThat(result).containsExactlyElementsOf(worksheets.sansarOnesWorksheets());
            assertThat(result).allMatch(worksheet -> worksheet.getUserId().equals(SANSAR_ONE_ID));
            verify(worksheetRepository, times(1)).findByUserIdOrderByIdAsc(SANSAR_ONE_ID);
            verify(worksheetRepository, never()).findAll();
        }

        @Test
        void list_keepsTheCreationOrderTheQueryReturns_theFrontendNeverSorts() {
            List<Worksheet> newestLast = worksheets.sansarOnesWorksheets();
            when(worksheetRepository.findByUserIdOrderByIdAsc(SANSAR_ONE_ID)).thenReturn(newestLast);

            assertThat(worksheetService.listByUser(SANSAR_ONE_ID)).containsExactlyElementsOf(newestLast);
        }

        @Test
        void userWithNoWorksheets_getsAnEmptyList() {
            when(worksheetRepository.findByUserIdOrderByIdAsc(USER_WITH_NO_WORKSHEETS_ID)).thenReturn(List.of());

            assertThat(worksheetService.listByUser(USER_WITH_NO_WORKSHEETS_ID)).isEmpty();
        }
    }

    @Nested
    class InternalPath {

        @Test
        void getById_returnsAnyonesWorksheet_withoutAnOwnershipCheck() {
            Worksheet sansarTwos = worksheets.otherUsersWorksheet();
            stubLookup(sansarTwos);

            assertThat(worksheetService.getById(sansarTwos.getId())).isSameAs(sansarTwos);
        }

        @Test
        void getById_missing_throwsNotFound_namingTheId() {
            Worksheet missing = worksheets.missingWorksheet();
            stubLookup(missing);

            assertThatThrownBy(() -> worksheetService.getById(missing.getId()))
                    .isInstanceOf(WorksheetNotFoundException.class)
                    .hasMessageContaining(String.valueOf(missing.getId()));
        }

        @Test
        void markSaved_draftWorksheet_becomesSaved() {
            Worksheet draft = worksheets.ownedWorksheet();
            stubLookup(draft);
            when(worksheetRepository.save(draft)).thenReturn(draft);

            Worksheet result = worksheetService.markSaved(draft.getId());

            assertThat(result.getStatus()).isEqualTo(WorksheetStatus.SAVED);
            verify(worksheetRepository, times(1)).save(draft);
        }

        @Test
        void markSaved_alreadySaved_staysSaved() {
            Worksheet saved = worksheets.savedWorksheet();
            stubLookup(saved);
            when(worksheetRepository.save(saved)).thenReturn(saved);

            assertThat(worksheetService.markSaved(saved.getId()).getStatus()).isEqualTo(WorksheetStatus.SAVED);
        }

        @Test
        void markSaved_worksOnAnyonesWorksheet_csvVerifiedOwnershipAtItsOwnEntry() {
            Worksheet sansarTwos = worksheets.otherUsersWorksheet();
            stubLookup(sansarTwos);
            when(worksheetRepository.save(sansarTwos)).thenReturn(sansarTwos);

            assertThat(worksheetService.markSaved(sansarTwos.getId()).getStatus()).isEqualTo(WorksheetStatus.SAVED);
        }

        @Test
        void markSaved_missing_throwsNotFound_andNeverSaves() {
            Worksheet missing = worksheets.missingWorksheet();
            stubLookup(missing);

            assertThatThrownBy(() -> worksheetService.markSaved(missing.getId()))
                    .isInstanceOf(WorksheetNotFoundException.class);

            verify(worksheetRepository, never()).save(any());
        }
    }

    @Nested
    @Tag("authz")
    class PurgeByUser {

        @Test
        void deletesOnlyTheGivenUsersWorksheets_inOneBulkDelete_andReturnsTheCount() {
            when(worksheetRepository.purgeByUserId(SANSAR_ONE_ID)).thenReturn(3);

            assertThat(worksheetService.purgeByUser(SANSAR_ONE_ID)).isEqualTo(3);

            verify(worksheetRepository, times(1)).purgeByUserId(SANSAR_ONE_ID);
            verify(worksheetRepository, never()).purgeByUserId(SANSAR_TWO_ID);
            verifyNoMoreInteractions(worksheetRepository);
        }

        @Test
        void aUserWithNoWorksheets_isASuccess_withZero() {
            when(worksheetRepository.purgeByUserId(USER_WITH_NO_WORKSHEETS_ID)).thenReturn(0);

            assertThat(worksheetService.purgeByUser(USER_WITH_NO_WORKSHEETS_ID)).isZero();
        }

        @Test
        void runningTwice_isSafe_theSecondRunFindsNothing() {
            when(worksheetRepository.purgeByUserId(SANSAR_ONE_ID)).thenReturn(2).thenReturn(0);

            assertThat(worksheetService.purgeByUser(SANSAR_ONE_ID)).isEqualTo(2);
            assertThat(worksheetService.purgeByUser(SANSAR_ONE_ID)).isZero();
        }

        @Test
        void theQuery_isScopedToOneUser_andIsAModifyingBulkDelete() throws Exception {
            Method purge = WorksheetRepository.class.getMethod("purgeByUserId", Long.class);

            assertThat(purge.isAnnotationPresent(Modifying.class)).isTrue();
            assertThat(purge.getAnnotation(Query.class).value())
                    .isEqualTo("DELETE FROM Worksheet w WHERE w.userId = :userId");
        }

        @Test
        void theServiceMethod_runsInATransaction_soTheBulkDeleteCanExecute() throws Exception {
            Method purge = WorksheetService.class.getMethod("purgeByUser", Long.class);

            assertThat(purge.isAnnotationPresent(Transactional.class)).isTrue();
        }
    }

}
