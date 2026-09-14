package com.studentfinancetracker.systemService;

import com.studentfinancetracker.systemService.Model.SystemEvent;
import com.studentfinancetracker.testSupportService.Fixtures;

import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

/**
 * Test data for systemService: audit events, and the HTTP requests the activity monitor sees.
 *
 * Flow:
 *   1. createSystemData: build every object fresh. Call it once per test, in @BeforeEach.
 *   2. getSystemData: return the data built by the last createSystemData call.
 *
 * Used by: every systemService test.
 * Uses: Fixtures.
 *
 * Notes:
 *   - SANSAR_ONE_ID is Fixtures.OWNER_USER_ID (5) and ADMIN_ONE_ID is Fixtures.COLLIDING_ID (1).
 *   - Events: userBanned is about SansarOne, banned by admin 1. loginFailed and adminCreated have
 *     no user id: a failed login has none, and admins are never stored in actor_user_id.
 *     newestFirst lists them in the order the feed query returns them.
 *   - Requests: each holds the method, the matched path pattern (null when no route matched), the
 *     raw URI, which contains ids the monitor must never record, and the final status.
 *     getOwnWorksheet is a 200 and getMissingWorksheet a 404 on the same route, createTransaction
 *     is a 200, chartsWhileAnalyticsDown is a 503 with a query string, redirect is a 302 (not an
 *     error) and unmappedPath is a 404 with no route at all.
 */
public final class TestData {

    public static final Long SANSAR_ONE_ID = Fixtures.OWNER_USER_ID;
    public static final Long ADMIN_ONE_ID = Fixtures.COLLIDING_ID;

    private static SystemData systemData;

    private TestData() {
    }

    public static SystemData createSystemData() {
        systemData = buildSystemData();
        return systemData;
    }

    public static SystemData getSystemData() {
        if (systemData == null) {
            throw new IllegalStateException("Call TestData.createSystemData() first (in @BeforeEach).");
        }
        return systemData;
    }

    public record SystemData(Events events, Requests requests) {
    }

    public record Events(
            SystemEvent userBanned,
            SystemEvent loginFailed,
            SystemEvent adminCreated
    ) {
        public List<SystemEvent> newestFirst() {
            return List.of(adminCreated, loginFailed, userBanned);
        }
    }

    public record Request(String method, String pathTemplate, String rawUri, int status) {
    }

    public record Requests(
            Request getOwnWorksheet,
            Request getMissingWorksheet,
            Request createTransaction,
            Request chartsWhileAnalyticsDown,
            Request redirect,
            Request unmappedPath
    ) {
    }

    private static SystemData buildSystemData() {
        Events events = new Events(
                event(1L, "USER_BANNED", SANSAR_ONE_ID, "sansarone", "account banned by admin (adminId=1)"),
                event(2L, "LOGIN_FAILED", null, "sansartwo", "login failed (bad credentials)"),
                event(3L, "ADMIN_CREATED", null, "admin_two", "admin account created by admin (adminId=1)"));

        Requests requests = new Requests(
                new Request("GET", "/worksheets/{id}", "/worksheets/10", 200),
                new Request("GET", "/worksheets/{id}", "/worksheets/99", 404),
                new Request("POST", "/transactions", "/transactions", 200),
                new Request("GET", "/charts", "/charts?worksheetId=10&groupBy=MONTH", 503),
                new Request("GET", "/auth/login", "/auth/login", 302),
                new Request("GET", null, "/no/such/path/12345", 404));

        return new SystemData(events, requests);
    }

    private static SystemEvent event(Long id, String type, Long actorUserId, String actorUsername, String message) {
        SystemEvent event = new SystemEvent(type, actorUserId, actorUsername, message);
        ReflectionTestUtils.setField(event, "id", id);
        return event;
    }

}