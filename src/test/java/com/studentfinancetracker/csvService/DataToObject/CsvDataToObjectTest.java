package com.studentfinancetracker.csvService.DataToObject;

import com.studentfinancetracker.csvService.Client.Worksheet.WorksheetClient;
import com.studentfinancetracker.csvService.Client.Worksheet.WorksheetData;
import com.studentfinancetracker.csvService.DataToObject.Respond.ImportResult;
import com.studentfinancetracker.csvService.DataToObject.Respond.PurgeResult;
import com.studentfinancetracker.csvService.DataToObject.Respond.SaveResult;
import com.studentfinancetracker.csvService.Exception.WorksheetAccessException;
import com.studentfinancetracker.csvService.Service.CsvFile;
import com.studentfinancetracker.csvService.Service.CsvImportService;
import com.studentfinancetracker.csvService.Service.CsvSaveService;
import com.studentfinancetracker.csvService.Service.CsvService;
import com.studentfinancetracker.csvService.Service.ImportOutcome;
import com.studentfinancetracker.csvService.Service.SaveOutcome;
import com.studentfinancetracker.csvService.TestData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.web.client.ResourceAccessException;

import static com.studentfinancetracker.csvService.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/**
 * Tests CsvDataToObject, where csvService enforces ownership: export and save check that the caller
 * owns the worksheet before anything is read or written, and import needs no check because it
 * creates a new worksheet owned by the caller.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - purgeStoredByUser is the internal path for account deletion. It has no caller to check: the
 *     user id comes from authenticationService, which took it from the user's own token, and only
 *     a service token can reach /internal/csv.
 */
@ExtendWith(MockitoExtension.class)
@Tag("authz")
class CsvDataToObjectTest {

    @Mock
    private CsvService csvService;

    @Mock
    private CsvImportService csvImportService;

    @Mock
    private CsvSaveService csvSaveService;

    @Mock
    private WorksheetClient worksheetClient;

    private CsvDataToObject dataToObject;
    private TestData.CsvData data;

    @BeforeEach
    void setUp() {
        TestData.createCsvData();
        data = TestData.getCsvData();
        dataToObject = new CsvDataToObject(csvService, csvImportService, csvSaveService, worksheetClient);
    }

    @Test
    void export_owner_isCheckedFirst_thenGetsTheFile() {
        CsvFile exported = data.worksheets().exportedFile();
        when(worksheetClient.getWorksheet(SANSAR_ONE_WORKSHEET_ID)).thenReturn(data.worksheets().sansarOnesWorksheet());
        when(csvService.exportWorksheet(SANSAR_ONE_WORKSHEET_ID)).thenReturn(exported);

        CsvFile result = dataToObject.exportWorksheet(SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID);

        assertThat(result).isSameAs(exported);
        InOrder order = inOrder(worksheetClient, csvService);
        order.verify(worksheetClient).getWorksheet(SANSAR_ONE_WORKSHEET_ID);
        order.verify(csvService).exportWorksheet(SANSAR_ONE_WORKSHEET_ID);
    }

    @ParameterizedTest
    @MethodSource("com.studentfinancetracker.csvService.TestData#notYoursOrMissing")
    void export_notYoursOrMissing_isNotFound_andNothingIsExported(Long worksheetId, WorksheetData reported) {
        when(worksheetClient.getWorksheet(worksheetId)).thenReturn(reported);

        assertThatThrownBy(() -> dataToObject.exportWorksheet(worksheetId, SANSAR_ONE_ID))
                .isInstanceOf(WorksheetAccessException.class)
                .hasMessage("Worksheet not found: " + worksheetId);

        verify(csvService, never()).exportWorksheet(anyLong());
    }

    @Test
    void save_owner_isSaved() {
        when(worksheetClient.getWorksheet(SANSAR_ONE_WORKSHEET_ID)).thenReturn(data.worksheets().sansarOnesWorksheet());
        when(csvSaveService.saveWorksheet(SANSAR_ONE_WORKSHEET_ID))
                .thenReturn(new SaveOutcome(STORED_CSV_ID, SANSAR_ONE_WORKSHEET_ID, data.worksheets().exportedFile().filename()));

        SaveResult result = dataToObject.saveWorksheet(SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID);

        assertThat(result).isEqualTo(new SaveResult(STORED_CSV_ID, SANSAR_ONE_WORKSHEET_ID,
                data.worksheets().exportedFile().filename(), "SAVED"));
    }

    @ParameterizedTest
    @MethodSource("com.studentfinancetracker.csvService.TestData#notYoursOrMissing")
    void save_notYoursOrMissing_isNotFound_andNothingIsSaved(Long worksheetId, WorksheetData reported) {
        when(worksheetClient.getWorksheet(worksheetId)).thenReturn(reported);

        assertThatThrownBy(() -> dataToObject.saveWorksheet(worksheetId, SANSAR_ONE_ID))
                .isInstanceOf(WorksheetAccessException.class);

        verify(csvSaveService, never()).saveWorksheet(anyLong());
    }

    @Test
    void ownershipIsSymmetric_sansarTwoCannotExportSansarOnesWorksheet() {
        when(worksheetClient.getWorksheet(SANSAR_ONE_WORKSHEET_ID)).thenReturn(data.worksheets().sansarOnesWorksheet());

        assertThatThrownBy(() -> dataToObject.exportWorksheet(SANSAR_ONE_WORKSHEET_ID, SANSAR_TWO_ID))
                .isInstanceOf(WorksheetAccessException.class);

        verify(csvService, never()).exportWorksheet(anyLong());
    }

    @Test
    void nullCaller_isRejected_failsClosed() {
        when(worksheetClient.getWorksheet(SANSAR_ONE_WORKSHEET_ID)).thenReturn(data.worksheets().sansarOnesWorksheet());

        assertThatThrownBy(() -> dataToObject.saveWorksheet(SANSAR_ONE_WORKSHEET_ID, null))
                .isInstanceOf(WorksheetAccessException.class);

        verify(csvSaveService, never()).saveWorksheet(anyLong());
    }

    @Test
    void largeOwnerId_isMatchedByValue_notByReference() {
        WorksheetData large = data.worksheets().largeOwnerWorksheet();
        when(worksheetClient.getWorksheet(LARGE_OWNER_WORKSHEET_ID)).thenReturn(large);
        when(csvService.exportWorksheet(LARGE_OWNER_WORKSHEET_ID)).thenReturn(data.worksheets().exportedFile());
        Long caller = Long.valueOf(LARGE_OWNER_ID.longValue());

        assertThat(caller).isNotSameAs(large.userId());
        dataToObject.exportWorksheet(LARGE_OWNER_WORKSHEET_ID, caller);

        verify(csvService, times(1)).exportWorksheet(LARGE_OWNER_WORKSHEET_ID);
    }

    @Test
    void worksheetServiceUnreachable_failsBeforeAnythingIsReadOrWritten() {
        when(worksheetClient.getWorksheet(SANSAR_ONE_WORKSHEET_ID)).thenThrow(new ResourceAccessException("down"));

        assertThatThrownBy(() -> dataToObject.saveWorksheet(SANSAR_ONE_WORKSHEET_ID, SANSAR_ONE_ID))
                .isInstanceOf(ResourceAccessException.class);

        verifyNoInteractions(csvService, csvSaveService);
    }

    @Test
    void import_needsNoOwnershipLookup_andUsesTheCallerAsTheNewWorksheetsOwner() {
        String content = data.files().withHeader();
        when(csvImportService.importCsv(SANSAR_ONE_ID, IMPORT_NAME, content))
                .thenReturn(new ImportOutcome(IMPORTED_WORKSHEET_ID, 3));

        ImportResult result = dataToObject.importCsv(SANSAR_ONE_ID, IMPORT_NAME, content);

        assertThat(result).isEqualTo(new ImportResult(IMPORTED_WORKSHEET_ID, 3,
                "Imported 3 transaction(s) into worksheet " + IMPORTED_WORKSHEET_ID));
        verify(csvImportService, times(1)).importCsv(SANSAR_ONE_ID, IMPORT_NAME, content);
        verifyNoInteractions(worksheetClient);
    }

    @Test
    void purgeStored_deletesForExactlyTheGivenUser_andReportsTheCount() {
        when(csvSaveService.purgeByUser(SANSAR_ONE_ID)).thenReturn(2);

        PurgeResult result = dataToObject.purgeStoredByUser(SANSAR_ONE_ID);

        assertThat(result).isEqualTo(new PurgeResult(2));
        verify(csvSaveService, times(1)).purgeByUser(SANSAR_ONE_ID);
        verify(csvSaveService, never()).purgeByUser(SANSAR_TWO_ID);
        verifyNoInteractions(worksheetClient, csvService, csvImportService);
    }

}
