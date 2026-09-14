package com.studentfinancetracker.csvService.Service;

import com.studentfinancetracker.csvService.Client.Worksheet.WorksheetClient;
import com.studentfinancetracker.csvService.Exception.WorksheetAccessException;
import com.studentfinancetracker.csvService.Model.StoredCsv;
import com.studentfinancetracker.csvService.Repository.StoredCsvRepository;
import com.studentfinancetracker.csvService.TestData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.ResourceAccessException;

import java.lang.reflect.Method;

import static com.studentfinancetracker.csvService.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/**
 * Tests CsvSaveService with its collaborators mocked: the worksheet is read, exported, stored and
 * then marked SAVED, in that order, and the stored copy carries the owner, the file and schema
 * version 1. purgeByUser deletes only the given user's stored copies in one bulk delete, and zero
 * rows is a success.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - A worksheet deleted between the ownership check and the save answers 404 instead of failing.
 *   - The steps are not atomic. If marking the worksheet SAVED fails after the copy is stored, the
 *     copy stays and the worksheet stays DRAFT. One test documents this known limitation.
 *   - The purge runs twice per account deletion, so a second run that finds nothing must succeed.
 *     These tests have no database, so the WHERE clause is checked on the @Query text.
 */
@ExtendWith(MockitoExtension.class)
class CsvSaveServiceTest {

    @Mock
    private CsvService csvService;

    @Mock
    private WorksheetClient worksheetClient;

    @Mock
    private StoredCsvRepository storedCsvRepository;

    private CsvSaveService saveService;
    private TestData.Worksheets worksheets;

    @BeforeEach
    void setUp() {
        TestData.createCsvData();
        worksheets = TestData.getCsvData().worksheets();
        saveService = new CsvSaveService(csvService, worksheetClient, storedCsvRepository);
    }

    private void storageAssignsId() {
        when(storedCsvRepository.save(any(StoredCsv.class))).thenAnswer(invocation -> {
            StoredCsv stored = invocation.getArgument(0);
            ReflectionTestUtils.setField(stored, "id", STORED_CSV_ID);
            return stored;
        });
    }

    @Test
    void save_readsTheWorksheet_exportsIt_storesIt_thenMarksItSaved_inThatOrder() {
        CsvFile exported = worksheets.exportedFile();
        when(worksheetClient.getWorksheet(SANSAR_ONE_WORKSHEET_ID)).thenReturn(worksheets.sansarOnesWorksheet());
        when(csvService.exportWorksheet(SANSAR_ONE_WORKSHEET_ID)).thenReturn(exported);
        storageAssignsId();

        SaveOutcome outcome = saveService.saveWorksheet(SANSAR_ONE_WORKSHEET_ID);

        InOrder order = inOrder(worksheetClient, csvService, storedCsvRepository);
        order.verify(worksheetClient).getWorksheet(SANSAR_ONE_WORKSHEET_ID);
        order.verify(csvService).exportWorksheet(SANSAR_ONE_WORKSHEET_ID);
        order.verify(storedCsvRepository).save(any(StoredCsv.class));
        order.verify(worksheetClient).markSaved(SANSAR_ONE_WORKSHEET_ID);

        assertThat(outcome.storedCsvId()).isEqualTo(STORED_CSV_ID);
        assertThat(outcome.worksheetId()).isEqualTo(SANSAR_ONE_WORKSHEET_ID);
        assertThat(outcome.filename()).isEqualTo(exported.filename());
    }

    @Test
    void storedCopy_carriesTheWorksheetOwner_theFile_andSchemaVersion1() {
        CsvFile exported = worksheets.exportedFile();
        when(worksheetClient.getWorksheet(SANSAR_ONE_WORKSHEET_ID)).thenReturn(worksheets.sansarOnesWorksheet());
        when(csvService.exportWorksheet(SANSAR_ONE_WORKSHEET_ID)).thenReturn(exported);
        storageAssignsId();

        saveService.saveWorksheet(SANSAR_ONE_WORKSHEET_ID);

        ArgumentCaptor<StoredCsv> stored = ArgumentCaptor.forClass(StoredCsv.class);
        verify(storedCsvRepository).save(stored.capture());
        assertThat(stored.getValue().getWorksheetId()).isEqualTo(SANSAR_ONE_WORKSHEET_ID);
        assertThat(stored.getValue().getUserId()).isEqualTo(worksheets.sansarOnesWorksheet().userId());
        assertThat(stored.getValue().getFilename()).isEqualTo(exported.filename());
        assertThat(stored.getValue().getContent()).isEqualTo(exported.content());
        assertThat(stored.getValue().getSchemaVersion()).isEqualTo(1);
    }

    @Test
    void worksheetVanished_beforeSaving_isNotFound_andNothingHappens() {
        when(worksheetClient.getWorksheet(SANSAR_ONE_WORKSHEET_ID)).thenReturn(null);

        assertThatThrownBy(() -> saveService.saveWorksheet(SANSAR_ONE_WORKSHEET_ID))
                .isInstanceOf(WorksheetAccessException.class);

        verifyNoInteractions(csvService, storedCsvRepository);
        verify(worksheetClient, never()).markSaved(anyLong());
    }

    @Test
    void storingFails_theWorksheetIsNeverMarkedSaved() {
        when(worksheetClient.getWorksheet(SANSAR_ONE_WORKSHEET_ID)).thenReturn(worksheets.sansarOnesWorksheet());
        when(csvService.exportWorksheet(SANSAR_ONE_WORKSHEET_ID)).thenReturn(worksheets.exportedFile());
        when(storedCsvRepository.save(any(StoredCsv.class))).thenThrow(new DataAccessResourceFailureException("db down"));

        assertThatThrownBy(() -> saveService.saveWorksheet(SANSAR_ONE_WORKSHEET_ID))
                .isInstanceOf(DataAccessResourceFailureException.class);

        verify(worksheetClient, never()).markSaved(anyLong());
    }

    @Test
    void markSavedFails_afterStoring_theStoredCopyStays_documentedResidual() {
        when(worksheetClient.getWorksheet(SANSAR_ONE_WORKSHEET_ID)).thenReturn(worksheets.sansarOnesWorksheet());
        when(csvService.exportWorksheet(SANSAR_ONE_WORKSHEET_ID)).thenReturn(worksheets.exportedFile());
        storageAssignsId();
        doThrow(new ResourceAccessException("down")).when(worksheetClient).markSaved(SANSAR_ONE_WORKSHEET_ID);

        assertThatThrownBy(() -> saveService.saveWorksheet(SANSAR_ONE_WORKSHEET_ID))
                .isInstanceOf(ResourceAccessException.class);

        verify(storedCsvRepository, times(1)).save(any(StoredCsv.class));
    }

    @Test
    @Tag("authz")
    void purge_deletesOnlyTheGivenUsersStoredCopies_inOneBulkDelete_andReturnsTheCount() {
        when(storedCsvRepository.purgeByUserId(SANSAR_ONE_ID)).thenReturn(4);

        assertThat(saveService.purgeByUser(SANSAR_ONE_ID)).isEqualTo(4);

        verify(storedCsvRepository, times(1)).purgeByUserId(SANSAR_ONE_ID);
        verify(storedCsvRepository, never()).purgeByUserId(SANSAR_TWO_ID);
        verifyNoMoreInteractions(storedCsvRepository);
        verifyNoInteractions(worksheetClient, csvService);
    }

    @Test
    void purge_aUserWithNothingStored_isASuccess_withZero_soItCanRunTwice() {
        when(storedCsvRepository.purgeByUserId(SANSAR_TWO_ID)).thenReturn(0);

        assertThat(saveService.purgeByUser(SANSAR_TWO_ID)).isZero();
    }

    @Test
    @Tag("authz")
    void purge_theQuery_isScopedToOneUser_andIsAModifyingBulkDelete() throws Exception {
        Method purge = StoredCsvRepository.class.getMethod("purgeByUserId", Long.class);

        assertThat(purge.isAnnotationPresent(Modifying.class)).isTrue();
        assertThat(purge.getAnnotation(Query.class).value())
                .isEqualTo("DELETE FROM StoredCsv s WHERE s.userId = :userId");
    }

    @Test
    void purge_runsInATransaction_soTheBulkDeleteCanExecute() throws Exception {
        assertThat(CsvSaveService.class.getMethod("purgeByUser", Long.class).isAnnotationPresent(Transactional.class))
                .isTrue();
    }

}
