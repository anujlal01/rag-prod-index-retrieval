package org.example.rag.ingest;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Verifies detection of deprecation banners and that clean text is not flagged. */
class DeprecationDetectorTest {

    private final DeprecationDetector detector = new DeprecationDetector();

    @Test
    void test_isDeprecated_detectsBanner() {
        // Happy path: an explicit deprecation phrase is detected.
        assertTrue(detector.isDeprecated("This article is deprecated and superseded by the new guide."));
    }

    @Test
    void test_isDeprecated_cleanTextNotFlagged() {
        // Edge: ordinary content must not be flagged.
        assertFalse(detector.isDeprecated("This guide explains how retrieval augmented generation works."));
    }

    @Test
    void test_stripBanners_removesDeprecatedSentence() {
        // The deprecated sentence is removed; the good sentence remains.
        String out = detector.stripBanners("This page is obsolete. RAG combines retrieval and generation.");
        assertFalse(out.toLowerCase().contains("obsolete"));
        assertTrue(out.contains("RAG combines retrieval"));
    }
}
