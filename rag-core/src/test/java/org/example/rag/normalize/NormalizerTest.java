package org.example.rag.normalize;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Covers the text-cleaning behaviour: hyphen rejoin, whitespace collapse, and empty input. */
class NormalizerTest {

    private final Normalizer normalizer = new Normalizer();

    @Test
    void test_normalize_rejoinsHyphenatedLineBreak() {
        // "inter-\nnational" should become one word "international".
        assertTrue(normalizer.normalize("inter-\nnational treaty").contains("international"));
    }

    @Test
    void test_normalize_collapsesWhitespace() {
        // Runs of spaces collapse to a single space; result is trimmed.
        assertEquals("a b c", normalizer.normalize("  a    b\t c  "));
    }

    @Test
    void test_normalize_emptyInput() {
        // Edge: null/empty input returns empty string, never throws.
        assertEquals("", normalizer.normalize(""));
        assertEquals("", normalizer.normalize(null));
    }
}
