package com.studentfinancetracker.csvService.Service;

import com.studentfinancetracker.csvService.Client.Transaction.TransactionWriteClient;
import com.studentfinancetracker.csvService.Client.Worksheet.WorksheetClient;
import com.studentfinancetracker.csvService.Client.Worksheet.WorksheetData;
import com.studentfinancetracker.csvService.Exception.CsvValidationException;
import com.studentfinancetracker.csvService.TestData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.web.client.ResourceAccessException;

import static com.studentfinancetracker.csvService.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Tests CsvImportService with the real CsvParser and the worksheet and transaction clients mocked:
 * a valid file creates a worksheet owned by the caller and writes every row into it, and a bad file
 * or a bad worksheet name creates nothing.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - The import is not atomic. Validating the whole file first stops bad files, but a network
 *     failure part way through leaves the rows already written. One test documents this known
 *     limitation.
 */
@ExtendWith(MockitoExtension.class)
class CsvImportServiceTest {

    @Mock
    private WorksheetClient worksheetClient;

    @Mock
    private TransactionWriteClient transactionWriteClient;

    private CsvImportService importService;
    private TestData.CsvData data;

    @BeforeEach
    void setUp() {
        TestData.createCsvData();
        data = TestData.getCsvData();
        importService = new CsvImportService(worksheetClient, transactionWriteClient, new CsvParser());
    }

    private void verifyNothingWasCreated() {
        verify(worksheetClient, never()).createCsvUploadWorksheet(anyLong(), anyString());
        verify(transactionWriteClient, never()).createTransaction(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @Tag("authz")
    void validFile_createsAWorksheetOwnedByTheCaller_andWritesEveryRowIntoIt() {
        WorksheetData created = data.worksheets().importedWorksheet();
        when(worksheetClient.createCsvUploadWorksheet(SANSAR_ONE_ID, IMPORT_NAME)).thenReturn(created);

        ImportOutcome outcome = importService.importCsv(SANSAR_ONE_ID, IMPORT_NAME, data.files().withHeader());

        ArgumentCaptor<Long> worksheetIds = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<Long> ownerIds = ArgumentCaptor.forClass(Long.class);
        ArgumentCaptor<String> descriptions = ArgumentCaptor.forClass(String.class);
        verify(transactionWriteClient, times(3)).createTransaction(worksheetIds.capture(), ownerIds.capture(),
                any(), any(), any(), any(), descriptions.capture());
        assertThat(worksheetIds.getAllValues()).containsOnly(created.id());
        assertThat(ownerIds.getAllValues()).containsOnly(SANSAR_ONE_ID);
        assertThat(descriptions.getAllValues())
                .containsExactly("SansarOne's lunch", "Rent, January", "SansarOne's paycheck");
        assertThat(outcome.worksheetId()).isEqualTo(created.id());
        assertThat(outcome.transactionCount()).isEqualTo(3);
        verify(worksheetClient, times(1)).createCsvUploadWorksheet(SANSAR_ONE_ID, IMPORT_NAME);
    }

    @Test
    void invalidFile_createsNothing_notEvenTheWorksheet() {
        assertThatThrownBy(() -> importService.importCsv(SANSAR_ONE_ID, IMPORT_NAME, fileWithRows(VALID_ROW, INVALID_ROW)))
                .isInstanceOf(CsvValidationException.class);

        verifyNothingWasCreated();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void blankWorksheetName_isRejected_beforeTheFileIsEvenRead(String name) {
        assertThatThrownBy(() -> importService.importCsv(SANSAR_ONE_ID, name, data.files().withHeader()))
                .isInstanceOf(CsvValidationException.class)
                .extracting(failure -> ((CsvValidationException) failure).getDetails())
                .asList().containsExactly("worksheet name must not be blank");

        verifyNothingWasCreated();
    }

    @Test
    void worksheetNameOf101Characters_isRejected() {
        assertThatThrownBy(() -> importService.importCsv(SANSAR_ONE_ID, "n".repeat(101), data.files().withHeader()))
                .isInstanceOf(CsvValidationException.class)
                .extracting(failure -> ((CsvValidationException) failure).getDetails())
                .asList().containsExactly("worksheet name exceeds 100 characters");

        verifyNothingWasCreated();
    }

    @Test
    void worksheetNameOfExactly100Characters_isAccepted() {
        String name = "n".repeat(100);
        when(worksheetClient.createCsvUploadWorksheet(SANSAR_ONE_ID, name)).thenReturn(data.worksheets().importedWorksheet());

        importService.importCsv(SANSAR_ONE_ID, name, fileWithRows(VALID_ROW));

        verify(worksheetClient, times(1)).createCsvUploadWorksheet(SANSAR_ONE_ID, name);
    }

    @Test
    void worksheetCreationFails_noTransactionIsWritten() {
        when(worksheetClient.createCsvUploadWorksheet(SANSAR_ONE_ID, IMPORT_NAME)).thenThrow(new ResourceAccessException("down"));

        assertThatThrownBy(() -> importService.importCsv(SANSAR_ONE_ID, IMPORT_NAME, data.files().withHeader()))
                .isInstanceOf(ResourceAccessException.class);

        verify(transactionWriteClient, never()).createTransaction(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void failureMidWrite_stopsThere_rowsAlreadyWrittenStay_documentedNonAtomicImport() {
        when(worksheetClient.createCsvUploadWorksheet(SANSAR_ONE_ID, IMPORT_NAME)).thenReturn(data.worksheets().importedWorksheet());
        doNothing().doThrow(new ResourceAccessException("down"))
                .when(transactionWriteClient).createTransaction(any(), any(), any(), any(), any(), any(), any());

        assertThatThrownBy(() -> importService.importCsv(SANSAR_ONE_ID, IMPORT_NAME, data.files().withHeader()))
                .isInstanceOf(ResourceAccessException.class);

        verify(transactionWriteClient, times(2)).createTransaction(any(), any(), any(), any(), any(), any(), any());
    }

}
