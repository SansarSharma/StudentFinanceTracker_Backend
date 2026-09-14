package com.studentfinancetracker.worksheetService;

import com.studentfinancetracker.testSupportService.Fixtures;
import com.studentfinancetracker.worksheetService.Enums.WorksheetSource;
import com.studentfinancetracker.worksheetService.Model.Worksheet;

import org.junit.jupiter.params.provider.Arguments;

import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.params.provider.Arguments.argumentSet;

/**
 * Test data for worksheetService: the worksheets the ownership and internal-path tests use.
 *
 * Flow:
 *   1. createWorksheets: build every worksheet fresh. Call it once per test, in @BeforeEach.
 *   2. getWorksheets: return the worksheets built by the last createWorksheets call.
 *   3. existsInRepository: whether a mocked repository should find a worksheet. Only the missing
 *      one is not there.
 *   4. The static Stream methods feed the parameterized tests, each with its own fresh worksheets:
 *      sansarOnesWorksheets (every worksheet SansarOne owns) and notYoursOrMissing (what SansarOne
 *      must not reach, SansarTwo's worksheet and the missing one, which must look identical to
 *      them).
 *
 * Used by: every worksheetService test.
 * Uses: Fixtures.
 *
 * Notes:
 *   - SansarOne (user 5) owns worksheet 10 (DRAFT, FRESH), 11, 12 (already SAVED) and 13 (from a
 *     CSV import). SansarTwo (user 7) owns worksheet 20. Worksheet 99 does not exist.
 *     USER_WITH_NO_WORKSHEETS_ID owns none.
 *   - The SAVED worksheet is in sansarOnesWorksheets on purpose: saving is a snapshot, so the
 *     worksheet stays editable.
 *   - User 1000 owns worksheet 30. LARGE_OWNER_ID is outside the range Java caches Long objects
 *     for, so an ownership check that compares with == instead of equals would fail on it.
 */
public final class TestData {

    public static final Long SANSAR_ONE_ID = Fixtures.OWNER_USER_ID;
    public static final Long SANSAR_TWO_ID = Fixtures.OTHER_USER_ID;
    public static final Long USER_WITH_NO_WORKSHEETS_ID = Fixtures.MISSING_USER_ID;
    public static final Long LARGE_OWNER_ID = 1000L;

    public static final String NEW_NAME = "SansarOne's Renamed Budget";
    public static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 1, 15, 12, 0);

    private static Worksheets worksheets;

    private TestData() {
    }

    public static Worksheets createWorksheets() {
        worksheets = buildWorksheets();
        return worksheets;
    }

    public static Worksheets getWorksheets() {
        if (worksheets == null) {
            throw new IllegalStateException("Call TestData.createWorksheets() first (in @BeforeEach).");
        }
        return worksheets;
    }

    public record Worksheets(
            Worksheet ownedWorksheet,
            Worksheet secondOwnedWorksheet,
            Worksheet savedWorksheet,
            Worksheet csvUploadWorksheet,
            Worksheet otherUsersWorksheet,
            Worksheet missingWorksheet,
            Worksheet largeOwnerIdWorksheet
    ) {
        public List<Worksheet> sansarOnesWorksheets() {
            return List.of(ownedWorksheet, secondOwnedWorksheet, savedWorksheet, csvUploadWorksheet);
        }
    }

    public static boolean existsInRepository(Worksheet worksheet) {
        return !Fixtures.MISSING_WORKSHEET_ID.equals(worksheet.getId());
    }

    private static Worksheets buildWorksheets() {
        Worksheet saved = worksheet(12L, SANSAR_ONE_ID, "SansarOne's September", WorksheetSource.FRESH);
        saved.markSaved();

        return new Worksheets(
                worksheet(Fixtures.OWNED_WORKSHEET_ID, SANSAR_ONE_ID, "SansarOne's Budget", WorksheetSource.FRESH),
                worksheet(11L, SANSAR_ONE_ID, "SansarOne's Rent Plan", WorksheetSource.FRESH),
                saved,
                worksheet(13L, SANSAR_ONE_ID, "SansarOne's Import", WorksheetSource.CSV_UPLOAD),
                worksheet(20L, SANSAR_TWO_ID, "SansarTwo's Budget", WorksheetSource.FRESH),
                worksheet(Fixtures.MISSING_WORKSHEET_ID, SANSAR_ONE_ID, "Never Saved", WorksheetSource.FRESH),
                worksheet(30L, LARGE_OWNER_ID, "Large Owner Id", WorksheetSource.FRESH));
    }

    private static Worksheet worksheet(Long id, Long ownerId, String name, WorksheetSource source) {
        Worksheet worksheet = new Worksheet(ownerId, name, source);
        ReflectionTestUtils.setField(worksheet, "id", id);
        ReflectionTestUtils.setField(worksheet, "createdAt", CREATED_AT);
        return worksheet;
    }

    public static Stream<Arguments> sansarOnesWorksheets() {
        Worksheets w = buildWorksheets();
        return Stream.of(
                argumentSet("ownedWorksheet (draft)", w.ownedWorksheet()),
                argumentSet("secondOwnedWorksheet", w.secondOwnedWorksheet()),
                argumentSet("savedWorksheet (still editable after save)", w.savedWorksheet()),
                argumentSet("csvUploadWorksheet", w.csvUploadWorksheet()));
    }

    public static Stream<Arguments> notYoursOrMissing() {
        Worksheets w = buildWorksheets();
        return Stream.of(
                argumentSet("SansarTwo's worksheet (not yours)", w.otherUsersWorksheet()),
                argumentSet("missing worksheet", w.missingWorksheet()));
    }

}
