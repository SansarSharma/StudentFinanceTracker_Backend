package com.studentfinancetracker.userService.Utility;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests ReservedUsernames, the rule that refuses student names which look like they speak for the
 * app or its staff.
 *
 * Flow:
 *   1. Every reserved name is refused: a reserved word on its own, between underscores, as a prefix
 *      or a suffix, with lookalike digits, spelled out one letter at a time, and the app's name.
 *   2. Every allowed name passes, including one with a reserved word inside a longer word.
 *   3. The accepted false positives are refused, so the trade-off stays visible.
 *   4. The two steps: an ordinary name is never flagged, and a flagged name with the reserved word
 *      only inside a word is let through by the word check.
 *   5. The reserved list is exactly the ruled words.
 *
 * Uses: TestData.
 */
class ReservedUsernamesTest {

    @ParameterizedTest
    @MethodSource("com.studentfinancetracker.userService.TestData#reservedUsernames")
    void reservedName_isReserved(String username) {
        assertThat(ReservedUsernames.isReserved(username)).isTrue();
    }

    @ParameterizedTest
    @MethodSource("com.studentfinancetracker.userService.TestData#allowedUsernames")
    void allowedName_isNotReserved(String username) {
        assertThat(ReservedUsernames.isReserved(username)).isFalse();
    }

    @ParameterizedTest
    @MethodSource("com.studentfinancetracker.userService.TestData#acceptedFalsePositives")
    void acceptedFalsePositive_isReserved_theTradeOffIsPinned(String username) {
        assertThat(ReservedUsernames.isReserved(username)).isTrue();
    }

    @Test
    void anOrdinaryName_isNeverFlagged() {
        assertThat(ReservedUsernames.isSuspicious("sansarone")).isFalse();
    }

    @Test
    void aReservedWordInsideAWord_isFlagged_butTheWordCheckLetsItPass() {
        assertThat(ReservedUsernames.isSuspicious("badminton_fan")).isTrue();
        assertThat(ReservedUsernames.isImpersonating("badminton_fan")).isFalse();
    }

    @Test
    void theReservedList_isExactlyTheRuledWords() {
        assertThat(ReservedUsernames.RESERVED).containsExactly(
                "admin", "owner", "staff", "moderator", "support", "official", "studentfinancetracker");
    }

}
