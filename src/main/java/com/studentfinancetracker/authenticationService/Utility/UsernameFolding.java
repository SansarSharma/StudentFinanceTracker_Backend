package com.studentfinancetracker.authenticationService.Utility;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Reduces a login username to one comparison form. A login matches an account only by its exact
 * trimmed, lowercased name, so 'ALICE' reaches alice while 'alicé' is an unknown username. Folding
 * still puts every spelling of a name (case, accents, invisible characters) into one rate-limit
 * bucket and under one name in the audit log, so changing the spelling neither earns extra
 * password guesses nor scatters the record of an attack across several names.
 *
 * Flow:
 *   1. fold: decompose the text (NFKD), remove accents and other combining marks, remove control
 *      and invisible formatting characters, recompose (NFC), trim and lowercase.
 *   2. auditName: the folded form cut to 50 characters, the width of the audit log's username
 *      column. Decomposition can make a string longer, and an over-long name would make the event
 *      log refuse the record.
 *
 * Used by: AuthController (rate-limit and cooldown key), AuthService (name on failed-login audit
 *          records), AuthRateLimitGuard (name on cooldown audit records).
 *
 * Notes:
 *   - It is never used for the credential check, for registration or for anything stored as an
 *     identity. Folding two different names together can at worst make them share a rate-limit
 *     bucket; it cannot change who is authenticated.
 */
public final class UsernameFolding {

    private static final int MAX_AUDIT_LENGTH = 50;

    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern INVISIBLE = Pattern.compile("[\\p{Cc}\\p{Cf}]+");

    private UsernameFolding() {
    }

    public static String fold(String username) {
        if (username == null) {
            return null;
        }
        String decomposed = Normalizer.normalize(username, Normalizer.Form.NFKD);
        String withoutMarks = COMBINING_MARKS.matcher(decomposed).replaceAll("");
        String visible = INVISIBLE.matcher(withoutMarks).replaceAll("");
        return Normalizer.normalize(visible, Normalizer.Form.NFC).strip().toLowerCase(Locale.ROOT);
    }

    public static String auditName(String username) {
        String folded = fold(username);
        if (folded == null || folded.length() <= MAX_AUDIT_LENGTH) {
            return folded;
        }
        int end = MAX_AUDIT_LENGTH;
        if (Character.isHighSurrogate(folded.charAt(end - 1))) {
            end--;
        }
        return folded.substring(0, end);
    }

}