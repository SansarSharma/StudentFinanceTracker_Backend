package com.studentfinancetracker.systemService.Config;

import com.studentfinancetracker.systemService.Service.ActivityCollector;
import com.studentfinancetracker.systemService.TestData;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Tests ActivityInterceptor: after a request it records the method, the matched path pattern and
 * the final status, never the real URL, so ids and query values never reach the monitor. A request
 * that matched no route is recorded as '(unmatched)', and a request that threw is still recorded
 * with its final status.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - complete plays a request through the interceptor the way Spring MVC does once the response is
 *     written.
 *   - The last test uses a real ActivityCollector and checks that no id from the raw URIs appears
 *     in the snapshot.
 */
@ExtendWith(MockitoExtension.class)
class ActivityInterceptorTest {

    @Mock
    private ActivityCollector collector;

    private ActivityInterceptor interceptor;
    private TestData.Requests requests;

    @BeforeEach
    void setUp() {
        TestData.createSystemData();
        requests = TestData.getSystemData().requests();
        interceptor = new ActivityInterceptor(collector);
    }

    private void complete(TestData.Request request, Exception thrown) {
        MockHttpServletRequest httpRequest = new MockHttpServletRequest(request.method(), request.rawUri());
        if (request.pathTemplate() != null) {
            httpRequest.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, request.pathTemplate());
        }
        MockHttpServletResponse httpResponse = new MockHttpServletResponse();
        httpResponse.setStatus(request.status());

        interceptor.afterCompletion(httpRequest, httpResponse, new Object(), thrown);
    }

    @Test
    void matchedRoute_recordsTheTemplate_notTheUrlWithTheId() {
        TestData.Request request = requests.getOwnWorksheet();

        complete(request, null);

        verify(collector, times(1)).record("GET", "/worksheets/{id}", 200);
        verify(collector, never()).record(anyString(), eq(request.rawUri()), anyInt());
    }

    @Test
    void queryStringValues_neverReachTheMonitor() {
        complete(requests.chartsWhileAnalyticsDown(), null);

        verify(collector, times(1)).record("GET", "/charts", 503);
    }

    @Test
    void unmatchedRoute_isBucketedAsUnmatched_neverTheRawUrl() {
        TestData.Request unmapped = requests.unmappedPath();

        complete(unmapped, null);

        verify(collector, times(1)).record("GET", "(unmatched)", 404);
        verify(collector, never()).record(anyString(), eq(unmapped.rawUri()), anyInt());
    }

    @Test
    void requestThatThrew_isStillRecorded_withItsFinalStatus() {
        complete(requests.getMissingWorksheet(), new IllegalStateException("boom"));

        verify(collector, times(1)).record("GET", "/worksheets/{id}", 404);
    }

    @Test
    void withARealCollector_noIdEverAppearsInTheSnapshot() {
        ActivityCollector realCollector = new ActivityCollector();
        ActivityInterceptor realInterceptor = new ActivityInterceptor(realCollector);
        for (TestData.Request request : new TestData.Request[]{
                requests.getOwnWorksheet(), requests.getMissingWorksheet(), requests.unmappedPath()}) {
            MockHttpServletRequest httpRequest = new MockHttpServletRequest(request.method(), request.rawUri());
            if (request.pathTemplate() != null) {
                httpRequest.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, request.pathTemplate());
            }
            MockHttpServletResponse httpResponse = new MockHttpServletResponse();
            httpResponse.setStatus(request.status());
            realInterceptor.afterCompletion(httpRequest, httpResponse, new Object(), null);
        }

        assertThat(realCollector.snapshot().byEndpoint().keySet())
                .containsExactlyInAnyOrder("GET /worksheets/{id}", "GET (unmatched)")
                .noneMatch(key -> key.contains("10") || key.contains("99") || key.contains("12345"));
    }

}
