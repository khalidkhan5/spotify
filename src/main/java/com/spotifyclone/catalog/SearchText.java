package com.spotifyclone.catalog;

import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Turns what the user typed into safe query strings.
 *
 * FULLTEXT "boolean mode" gives special meaning to characters like + - * " ( ) ~ < > @.
 * If we passed user input straight through, "AC/DC" or a stray quote could break the query
 * or change its meaning. So we keep only letters and digits, then build:
 *     "love song" →  "+love* +song*"
 *     (+ = word must be present, * = prefix match, so "lov" finds "love" while typing)
 *
 * InnoDB ignores words shorter than 3 characters (innodb_ft_min_token_size = 3), so those
 * are dropped. If nothing is left (query "Yo"), we fall back to a LIKE '%Yo%' scan.
 */
final class SearchText {

    private static final int MIN_FULLTEXT_WORD = 3;

    private SearchText() {}

    static String clean(String raw) {
        return raw == null ? "" : raw.replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    /** Empty when no word is long enough for the FULLTEXT index. */
    static Optional<String> booleanModeQuery(String cleaned) {
        String q = Arrays.stream(cleaned.split("\\s+"))
                .filter(w -> w.length() >= MIN_FULLTEXT_WORD)
                .map(w -> "+" + w + "*")
                .collect(Collectors.joining(" "));
        return q.isEmpty() ? Optional.empty() : Optional.of(q);
    }

    /** '%term%'. Cleaned text has no % or _ left, so no LIKE-escaping is needed. */
    static String likePattern(String cleaned) {
        return "%" + cleaned + "%";
    }
}
