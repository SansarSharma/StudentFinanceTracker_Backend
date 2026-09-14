package com.studentfinancetracker.analyticsService.DataToObject;

import com.studentfinancetracker.analyticsService.Client.Transaction.TransactionClient;
import com.studentfinancetracker.analyticsService.Client.Worksheet.WorksheetClient;
import com.studentfinancetracker.analyticsService.DataToObject.Respond.BreakdownEntry;
import com.studentfinancetracker.analyticsService.DataToObject.Respond.WorksheetAnalyticsResponse;
import com.studentfinancetracker.analyticsService.Enums.TimeGrouping;
import com.studentfinancetracker.analyticsService.Enums.TransactionCategory;
import com.studentfinancetracker.analyticsService.Exception.WorksheetAccessException;
import com.studentfinancetracker.analyticsService.Service.AnalyticsService;
import com.studentfinancetracker.analyticsService.TestData;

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

import java.math.BigDecimal;

import static com.studentfinancetracker.analyticsService.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/**
 * Tests AnalyticsDataToObject: the public entry checks ownership before any transaction is fetched,
 * and the internal entry, used by chartService after its own check, computes without one.
 *
 * Uses: TestData, the real AnalyticsService with both of its clients mocked, so a test can show
 *       that no transaction is fetched for a caller who does not own the worksheet.
 */
@ExtendWith(MockitoExtension.class)
@Tag("authz")
class AnalyticsDataToObjectTest {

    @Mock
    private TransactionClient transactionClient;

    @Mock
    private WorksheetClient worksheetClient;

    private AnalyticsDataToObject dataToObject;
    private TestData.Transactions transactions;

    @BeforeEach
    void setUp() {
        TestData.createTransactions();
        transactions = TestData.getTransactions();
        dataToObject = new AnalyticsDataToObject(new AnalyticsService(transactionClient, worksheetClient));
    }

    @Test
    void owner_isCheckedFirst_thenTheirAnalyticsAreComputed() {
        when(worksheetClient.ownerOf(SANSAR_ONE_WORKSHEET_ID)).thenReturn(SANSAR_ONE_ID);
        when(transactionClient.fetchByWorksheet(SANSAR_ONE_WORKSHEET_ID)).thenReturn(transactions.sansarOnesWorksheet());

        WorksheetAnalyticsResponse response = dataToObject.forWorksheet(SANSAR_ONE_WORKSHEET_ID, TimeGrouping.MONTH, SANSAR_ONE_ID);

        InOrder order = inOrder(worksheetClient, transactionClient);
        order.verify(worksheetClient).ownerOf(SANSAR_ONE_WORKSHEET_ID);
        order.verify(transactionClient).fetchByWorksheet(SANSAR_ONE_WORKSHEET_ID);

        assertThat(response.netBalance()).isEqualByComparingTo("1027.50");
        assertThat(response.transactionCount()).isEqualTo(7);
        assertThat(response.breakdown()).hasSize(4);
        assertThat(response.breakdown().get(0)).isEqualTo(new BreakdownEntry(
                "2026-01", TransactionCategory.FOOD, new BigDecimal("0.00"), new BigDecimal("52.50"), new BigDecimal("-52.50"), 2));
    }

    @ParameterizedTest
    @MethodSource("com.studentfinancetracker.analyticsService.TestData#notYoursOrMissing")
    void notYoursOrMissing_isRejected_andNoTransactionIsEverFetched(Long worksheetId, Long reportedOwner) {
        when(worksheetClient.ownerOf(worksheetId)).thenReturn(reportedOwner);

        assertThatThrownBy(() -> dataToObject.forWorksheet(worksheetId, TimeGrouping.MONTH, SANSAR_ONE_ID))
                .isInstanceOf(WorksheetAccessException.class);

        verify(transactionClient, never()).fetchByWorksheet(anyLong());
    }

    @Test
    void worksheetServiceUnreachable_failsBeforeAnyFetch() {
        when(worksheetClient.ownerOf(SANSAR_ONE_WORKSHEET_ID)).thenThrow(new ResourceAccessException("Read timed out"));

        assertThatThrownBy(() -> dataToObject.forWorksheet(SANSAR_ONE_WORKSHEET_ID, TimeGrouping.MONTH, SANSAR_ONE_ID))
                .isInstanceOf(ResourceAccessException.class);

        verify(transactionClient, never()).fetchByWorksheet(anyLong());
    }

    @Test
    void internalPath_computesWithoutAnOwnershipCheck_chartVerifiedAtItsOwnEntry() {
        when(transactionClient.fetchByWorksheet(SANSAR_TWO_WORKSHEET_ID)).thenReturn(transactions.sansarOnesWorksheet());

        WorksheetAnalyticsResponse response = dataToObject.forWorksheetInternal(SANSAR_TWO_WORKSHEET_ID, TimeGrouping.MONTH);

        assertThat(response.worksheetId()).isEqualTo(SANSAR_TWO_WORKSHEET_ID);
        verifyNoInteractions(worksheetClient);
    }

}
