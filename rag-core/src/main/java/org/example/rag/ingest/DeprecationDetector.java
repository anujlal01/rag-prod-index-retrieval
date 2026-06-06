package org.example.rag.ingest;

import java.util.regex.Pattern;

/**
 * Detects deprecation/obsolescence banners in source text so stale content can be excluded.
 * A page is treated as deprecated if its text contains a banner-like phrase
 * ("deprecated", "obsolete", "no longer maintained", "superseded by", "outdated"...).
 *
 * <p>Caveat: this is free-text matching, so an article that merely <em>discusses</em>
 * deprecation can be falsely flagged. In production, prefer a structured signal — a wiki's
 * banner template, an HTTP header, or an explicit version/status field — over prose. See
 * README "Versioning &amp; deprecation".
 */
public class DeprecationDetector {

    // Regex pattern matching common deprecation phrases.
    // (?i) makes the match case-insensitive.
    // \\b ensures matching on word boundaries so partial words like "obsoleted" or "outdates" are not misflagged.
    private static final Pattern BANNER = Pattern.compile(
            "(?i)\\b(deprecated|obsolete|out[- ]?of[- ]?date|outdated|"
          + "no longer (maintained|supported|recommended|in use)|"
          + "superseded by|this (article|page|document|section) is (outdated|obsolete|deprecated))\\b");

    /**
     * Scans the text input and returns true if it contains any match for the deprecation banner regex.
     *
     * @param text Raw or cleaned document/chunk text.
     * @return True if a deprecation match is found, false otherwise.
     */
    public boolean isDeprecated(String text) {
        return text != null && BANNER.matcher(text).find();
    }

    /**
     * Splits the text input into sentences and removes any sentence that matches the deprecation banner.
     * Leaves other sentences intact to allow clean indexing of non-deprecated portions.
     *
     * @param text Raw or cleaned document/chunk text.
     * @return Cleaned string with deprecated sentences omitted.
     */
    public String stripBanners(String text) {
        if (text == null || text.isBlank()) return "";
        StringBuilder sb = new StringBuilder();
        // Split by punctuation followed by whitespace, keeping the punctuation (lookbehind (?<=[.!?]))
        for (String sentence : text.split("(?<=[.!?])\\s+")) {
            // Only keep sentences that do not contain a deprecation banner
            if (!BANNER.matcher(sentence).find()) {
                sb.append(sentence).append(' ');
            }
        }
        return sb.toString().strip();
    }
}

