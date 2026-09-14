package com.studentfinancetracker.chartService.Client;

import com.studentfinancetracker.chartService.Client.Analytics.AnalyticsBreakdownCell;
import com.studentfinancetracker.chartService.Client.Analytics.AnalyticsData;
import com.studentfinancetracker.chartService.Client.Analytics.AnalyticsRestClient;
import com.studentfinancetracker.chartService.Enums.TimeGrouping;
import com.studentfinancetracker.chartService.TestData;
import com.studentfinancetracker.testSupportService.FakeUpstream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.stream.Collectors;

import static com.studentfinancetracker.chartService.TestData.SANSAR_ONE_WORKSHEET_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests chartService's AnalyticsRestClient against a fake analyticsService: the request it sends,
 * every grouping forwarded by name, how it reads the analytics, and that a failing or hanging
 * analyticsService fails the call within the read timeout.
 *
 * Uses: TestData, FakeUpstream.
 *
 * Notes:
 *   - Responses are built in analyticsService's JSON shape from TestData objects.
 *   - Every module keeps its own copy of the enums, so a category this module does not know fails
 *     the call (503).
 */
class AnalyticsRestClientTest {

    private static final String SERVICE_TOKEN = "test-service-token";

    private FakeUpstream analyticsService;
    private AnalyticsRestClient client;
    private TestData.Analytics analytics;

    @BeforeEach
    void setUp() throws IOException {
        TestData.createAnalytics();
        analytics = TestData.getAnalytics();
        analyticsService = FakeUpstream.start();
        client = new AnalyticsRestClient(analyticsService.baseUrl(), SERVICE_TOKEN,
                Duration.ofSeconds(2), Duration.ofMillis(500));
    }

    @AfterEach
    void tearDown() {
        analyticsService.close();
    }

    private static String toJson(AnalyticsData data) {
        String cells = data.breakdown().stream().map(AnalyticsRestClientTest::toJson).collect(Collectors.joining(","));
        return """
                {"worksheetId":%d,"groupBy":"%s","totalGain":%s,"totalExpense":%s,"totalNetZero":%s,
                 "netBalance":%s,"transactionCount":%d,"breakdown":[%s]}
                """.formatted(data.worksheetId(), data.groupBy(), data.totalGain().toPlainString(),
                data.totalExpense().toPlainString(), data.totalNetZero().toPlainString(),
                data.netBalance().toPlainString(), data.transactionCount(), cells);
    }

    private static String toJson(AnalyticsBreakdownCell cell) {
        return """
                {"period":"%s","category":"%s","totalGain":%s,"totalExpense":%s,"net":%s,"count":%d}
                """.formatted(cell.period(), cell.category(), cell.totalGain().toPlainString(),
                cell.totalExpense().toPlainString(), cell.net().toPlainString(), cell.count()).strip();
    }

    @Test
    void analyticsResult_isMappedFieldByField() {
        AnalyticsData expected = analytics.sansarOnesMonth();
        analyticsService.respond(200, toJson(expected));

        AnalyticsData result = client.fetchAnalytics(SANSAR_ONE_WORKSHEET_ID, TimeGrouping.MONTH);

        assertThat(result).usingRecursiveComparison()
                .withComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .isEqualTo(expected);
        assertThat(analyticsService.lastPath()).isEqualTo("/internal/analytics");
        assertThat(analyticsService.lastQuery()).isEqualTo("worksheetId=" + SANSAR_ONE_WORKSHEET_ID + "&groupBy=MONTH");
    }

    @ParameterizedTest
    @EnumSource(TimeGrouping.class)
    void everyGrouping_isForwardedByName(TimeGrouping groupBy) {
        analyticsService.respond(200, toJson(analytics.emptyWorksheet()));

        client.fetchAnalytics(SANSAR_ONE_WORKSHEET_ID, groupBy);

        assertThat(analyticsService.lastQuery()).endsWith("groupBy=" + groupBy.name());
    }

    @Test
    @Tag("authz")
    void everyCall_carriesTheServiceToken() {
        analyticsService.respond(200, toJson(analytics.emptyWorksheet()));

        client.fetchAnalytics(SANSAR_ONE_WORKSHEET_ID, TimeGrouping.MONTH);

        assertThat(analyticsService.lastServiceToken()).isEqualTo(SERVICE_TOKEN);
    }

    @Test
    void unknownCategory_failsTheCall_theDuplicatedEnumDiscipline() {
        analyticsService.respond(200, toJson(analytics.sansarOnesMonth()).replace("\"FOOD\"", "\"TRAVEL\""));

        assertThatThrownBy(() -> client.fetchAnalytics(SANSAR_ONE_WORKSHEET_ID, TimeGrouping.MONTH))
                .isInstanceOf(RestClientException.class);
    }

    @Test
    void analyticsServiceError_500_propagates_soTheHandlerReturns503() {
        analyticsService.respond(500, "{\"status\":500}");

        assertThatThrownBy(() -> client.fetchAnalytics(SANSAR_ONE_WORKSHEET_ID, TimeGrouping.MONTH))
                .isInstanceOf(RestClientException.class);
    }

    @Test
    void hungAnalyticsService_failsFast_atTheReadTimeout() {
        analyticsService.respondSlowly(3_000, 200, toJson(analytics.emptyWorksheet()));

        long start = System.nanoTime();
        assertThatThrownBy(() -> client.fetchAnalytics(SANSAR_ONE_WORKSHEET_ID, TimeGrouping.MONTH))
                .isInstanceOf(RestClientException.class);

        assertThat(Duration.ofNanos(System.nanoTime() - start).toMillis()).isLessThan(2_000);
    }

}
