package com.studentfinancetracker.chartService.DataToObject;

import com.studentfinancetracker.chartService.Client.Analytics.AnalyticsClient;
import com.studentfinancetracker.chartService.Client.Worksheet.WorksheetClient;
import com.studentfinancetracker.chartService.DataToObject.Respond.WorksheetChartsResponse;
import com.studentfinancetracker.chartService.Enums.TimeGrouping;
import com.studentfinancetracker.chartService.Exception.WorksheetAccessException;
import com.studentfinancetracker.chartService.Service.ChartService;
import com.studentfinancetracker.chartService.TestData;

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

import static com.studentfinancetracker.chartService.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/**
 * Tests ChartDataToObject: ownership is checked before analyticsService is called, and a caller who
 * does not own the worksheet, or an unreachable worksheetService, stops the request before any
 * chart is built.
 *
 * Uses: TestData, the real ChartService with both of its clients mocked, so a test can show that
 *       analyticsService is never called for a caller who does not own the worksheet.
 */
@ExtendWith(MockitoExtension.class)
@Tag("authz")
class ChartDataToObjectTest {

    @Mock
    private AnalyticsClient analyticsClient;

    @Mock
    private WorksheetClient worksheetClient;

    private ChartDataToObject dataToObject;
    private TestData.Analytics analytics;

    @BeforeEach
    void setUp() {
        TestData.createAnalytics();
        analytics = TestData.getAnalytics();
        dataToObject = new ChartDataToObject(new ChartService(analyticsClient, worksheetClient));
    }

    @Test
    void owner_isCheckedFirst_thenTheirChartsAreBuilt() {
        when(worksheetClient.ownerOf(SANSAR_ONE_WORKSHEET_ID)).thenReturn(SANSAR_ONE_ID);
        when(analyticsClient.fetchAnalytics(SANSAR_ONE_WORKSHEET_ID, TimeGrouping.MONTH)).thenReturn(analytics.sansarOnesMonth());

        WorksheetChartsResponse response = dataToObject.forWorksheet(SANSAR_ONE_WORKSHEET_ID, TimeGrouping.MONTH, SANSAR_ONE_ID);

        InOrder order = inOrder(worksheetClient, analyticsClient);
        order.verify(worksheetClient).ownerOf(SANSAR_ONE_WORKSHEET_ID);
        order.verify(analyticsClient).fetchAnalytics(SANSAR_ONE_WORKSHEET_ID, TimeGrouping.MONTH);

        assertThat(response.worksheetId()).isEqualTo(SANSAR_ONE_WORKSHEET_ID);
        assertThat(response.groupBy()).isEqualTo("MONTH");
        assertThat(response.graphs().keySet()).containsExactly("pie", "bar", "line", "groupedBar", "stackedBar");
        assertThat(response.graphs().get("pie").labels()).containsExactly("FOOD", "SCHOOL", "RENT", "MISCELLANEOUS");
    }

    @ParameterizedTest
    @MethodSource("com.studentfinancetracker.chartService.TestData#notYoursOrMissing")
    void notYoursOrMissing_isRejected_andAnalyticsIsNeverCalled(Long worksheetId, Long reportedOwner) {
        when(worksheetClient.ownerOf(worksheetId)).thenReturn(reportedOwner);

        assertThatThrownBy(() -> dataToObject.forWorksheet(worksheetId, TimeGrouping.MONTH, SANSAR_ONE_ID))
                .isInstanceOf(WorksheetAccessException.class);

        verify(analyticsClient, never()).fetchAnalytics(anyLong(), any());
    }

    @Test
    void worksheetServiceUnreachable_failsBeforeAnalyticsIsCalled() {
        when(worksheetClient.ownerOf(SANSAR_ONE_WORKSHEET_ID)).thenThrow(new ResourceAccessException("Read timed out"));

        assertThatThrownBy(() -> dataToObject.forWorksheet(SANSAR_ONE_WORKSHEET_ID, TimeGrouping.MONTH, SANSAR_ONE_ID))
                .isInstanceOf(ResourceAccessException.class);

        verify(analyticsClient, never()).fetchAnalytics(anyLong(), any());
    }

}
