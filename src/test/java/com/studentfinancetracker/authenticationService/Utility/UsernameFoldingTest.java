package com.studentfinancetracker.authenticationService.Utility;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests UsernameFolding, which feeds exactly two things: the login rate-limit key and the
 * failed-login audit name. Every spelling of one name must fold to one key, so changing the
 * spelling never earns a fresh bucket. Folding is never used for the credential lookup or for
 * registration; AuthControllerTest and AuthServiceTest cover that.
 *
 * Uses: TestData.
 *
 * Notes:
 *   - Folding is not transliteration: "ß" stays "ß" and never becomes "ss", so "straße" and
 *     "strasse" get separate per-username buckets while the per-address bucket applies to both. A
 *     login matches only the exact stored name, so neither spelling reaches another account.
 *   - auditName cuts to the 50-character audit column, because a longer name would make the event
 *     log refuse the record. A name can grow when folded (one "ffi" ligature becomes three
 *     characters), and the cut never splits an emoji in half.
 */
@Tag("authz")
class UsernameFoldingTest {

    @ParameterizedTest
    @MethodSource("com.studentfinancetracker.authenticationService.TestData#foldedTwinsOfSansarOne")
    void everySpellingOfSansarOne_foldsToSansarOne_soItCannotGetItsOwnBucket(String typed) {
        assertThat(UsernameFolding.fold(typed)).isEqualTo("sansarone");
    }

    @Test
    void differentNames_stayDifferent() {
        assertThat(UsernameFolding.fold("sansar_one")).isEqualTo("sansar_one");
        assertThat(UsernameFolding.fold("sansartwo")).isEqualTo("sansartwo");
        assertThat(UsernameFolding.fold("sansarone1")).isEqualTo("sansarone1");
    }

    @Test
    void turkishDottedCapitalI_foldsToAPlainI_inEveryLocale() {
        assertThat(UsernameFolding.fold("İstanbul")).isEqualTo("istanbul");
    }

    @Test
    void nullStaysNull_notACrash() {
        assertThat(UsernameFolding.fold(null)).isNull();
    }

    @Test
    void aNameMadeOnlyOfInvisibleCharacters_foldsToEmpty_notACrash() {
        assertThat(UsernameFolding.fold("\u200B\u00AD\u0301")).isEmpty();
    }

    @Test
    void foldingIsNotTransliteration_esszettStaysEsszett() {
        assertThat(UsernameFolding.fold("straße")).isEqualTo("straße").isNotEqualTo("strasse");
    }

    @Nested
    class AuditName {

        @Test
        void aNormalName_isJustItsFoldedForm() {
            assertThat(UsernameFolding.auditName("  Sansaroné ")).isEqualTo("sansarone");
        }

        @Test
        void aNameOfExactly50Characters_isKeptWhole() {
            String fifty = "b".repeat(50);

            assertThat(UsernameFolding.auditName(fifty)).isEqualTo(fifty);
        }

        @Test
        void aNameThatGrowsWhenFolded_isCutTo50() {
            String folded = UsernameFolding.auditName("ﬃ".repeat(20));

            assertThat(folded).hasSize(50).isEqualTo("ffi".repeat(20).substring(0, 50));
        }

        @Test
        void theCutNeverSplitsAnEmojiInHalf() {
            String folded = UsernameFolding.auditName("a".repeat(49) + "🙂" + "tail");

            assertThat(folded).isEqualTo("a".repeat(49));
            assertThat(Character.isHighSurrogate(folded.charAt(folded.length() - 1))).isFalse();
        }

        @Test
        void nullStaysNull() {
            assertThat(UsernameFolding.auditName(null)).isNull();
        }
    }

}
