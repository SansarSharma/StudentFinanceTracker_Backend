package com.studentfinancetracker.userService.Utility;

import java.util.ArrayList;
import java.util.List;

/**
 * Decides whether a new student username looks like it speaks for the app or its staff, such as
 * 'admin', 'the_admin_01' or 'a_d_m_i_n'. Registration refuses such a name, so no student account
 * can pass itself off as an official one to other users or in the audit log.
 *
 * Flow:
 *   1. isSuspicious, the cheap flag: map the lookalike digits to letters (0 to o, 1 to i, 3 to e,
 *      4 to a, 5 to s, 7 to t), remove the underscores, and flag the name if any reserved word
 *      appears anywhere in it. Most names are not flagged and pass straight away.
 *   2. isImpersonating, the check that decides for a flagged name: map the lookalike digits again,
 *      keeping the underscores, and split the name into words at the underscores, dropping empty
 *      ones. A run of consecutive single-letter words is joined into one word, so 'a_d_m_i_n'
 *      becomes 'admin'. The name is impersonating if any word starts or ends with a reserved word
 *      (a word equal to one does both).
 *   3. isReserved: true only when both steps say so.
 *
 * Used by: UserService.register.
 *
 * Notes:
 *   - The input is a username that is already trimmed, lowercased and valid under the format rule
 *     (a-z, 0-9 and underscore only).
 *   - The mapped form exists only for checking. The name is stored exactly as the student typed it,
 *     after normalizing.
 *   - The word check is deliberately broad, so a few ordinary names are refused too: 'staffordshire'
 *     starts with 'staff' and 'landowner' ends with 'owner'. A word that only contains a reserved
 *     word in its middle passes, so 'badminton_fan' is allowed.
 *   - Admin accounts and the bootstrap admin are created by adminService and never pass through
 *     here.
 */
public final class ReservedUsernames {

    public static final List<String> RESERVED = List.of(
            "admin", "owner", "staff", "moderator", "support", "official", "studentfinancetracker");

    private ReservedUsernames() {
    }

    public static boolean isReserved(String username) {
        return isSuspicious(username) && isImpersonating(username);
    }

    static boolean isSuspicious(String username) {
        String flattened = mapLookalikeDigits(username).replace("_", "");
        return RESERVED.stream().anyMatch(flattened::contains);
    }

    static boolean isImpersonating(String username) {
        return wordsOf(mapLookalikeDigits(username)).stream()
                .anyMatch(word -> RESERVED.stream()
                        .anyMatch(reserved -> word.startsWith(reserved) || word.endsWith(reserved)));
    }

    private static String mapLookalikeDigits(String username) {
        StringBuilder mapped = new StringBuilder(username.length());
        for (char character : username.toCharArray()) {
            mapped.append(switch (character) {
                case '0' -> 'o';
                case '1' -> 'i';
                case '3' -> 'e';
                case '4' -> 'a';
                case '5' -> 's';
                case '7' -> 't';
                default -> character;
            });
        }
        return mapped.toString();
    }

    private static List<String> wordsOf(String mapped) {
        List<String> words = new ArrayList<>();
        StringBuilder singleLetters = new StringBuilder();
        for (String part : mapped.split("_")) {
            if (part.isEmpty()) {
                continue;
            }
            if (part.length() == 1 && Character.isLetter(part.charAt(0))) {
                singleLetters.append(part);
                continue;
            }
            if (!singleLetters.isEmpty()) {
                words.add(singleLetters.toString());
                singleLetters.setLength(0);
            }
            words.add(part);
        }
        if (!singleLetters.isEmpty()) {
            words.add(singleLetters.toString());
        }
        return words;
    }

}
