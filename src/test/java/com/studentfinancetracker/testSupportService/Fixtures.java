package com.studentfinancetracker.testSupportService;

/**
 * Shared ids, so the tests of every module tell the same story: user 5 owns worksheet 10, user 7 is
 * a second user who owns nothing here, user 404 and worksheet 99 do not exist.
 *
 * Used by: the TestData class of every module.
 *
 * Notes:
 *   - Ids only, never a module's types, so each module's tests can still be moved out on their own.
 *     A module's TestData may give user 7 data of its own, such as worksheet 20.
 *   - COLLIDING_ID is 1: user 1 and admin 1 both get a token subject of 1, which is the case the
 *     subject-collision tests cover.
 */
public final class Fixtures {

    public static final Long OWNER_USER_ID = 5L;
    public static final Long OTHER_USER_ID = 7L;
    public static final Long MISSING_USER_ID = 404L;

    public static final Long OWNED_WORKSHEET_ID = 10L;
    public static final Long MISSING_WORKSHEET_ID = 99L;

    public static final Long COLLIDING_ID = 1L;

    private Fixtures() {
    }

}
