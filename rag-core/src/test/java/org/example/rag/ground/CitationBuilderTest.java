package org.example.rag.ground;

import org.example.rag.model.Chunk;
import org.example.rag.model.Citation;
import org.example.rag.model.RetrievedChunk;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies numbered-context construction, used-citation extraction, and grounding validation. */
class CitationBuilderTest {

    private final CitationBuilder builder = new CitationBuilder();

    private RetrievedChunk rc(String id, String title, String text) {
        return new RetrievedChunk(new Chunk(id, "d", title, "src", 0, text, Map.of()), 1.0);
    }

    @Test
    void test_build_numbersSourcesFromOne() {
        CitationBuilder.Context ctx = builder.build(List.of(
                rc("a", "Alpha", "alpha text"),
                rc("b", "Beta", "beta text")));
        assertEquals(2, ctx.citations().size());
        assertEquals(1, ctx.citations().get(0).marker());
        assertTrue(ctx.text().contains("[1]"));
        assertTrue(ctx.text().contains("[2]"));
    }

    @Test
    void test_usedIn_returnsOnlyCitedSources() {
        List<Citation> available = List.of(
                new Citation(1, "Alpha", "s1", "a"),
                new Citation(2, "Beta", "s2", "b"));
        // Answer cites only [2].
        List<Citation> used = builder.usedIn("The answer relies on source [2].", available);
        assertEquals(1, used.size());
        assertEquals(2, used.get(0).marker());
    }

    @Test
    void test_isGrounded_falseWhenMarkerOutOfRange() {
        List<Citation> available = List.of(new Citation(1, "Alpha", "s1", "a"));
        assertTrue(builder.isGrounded("Grounded answer [1].", available));
        assertFalse(builder.isGrounded("Hallucinated citation [5].", available)); // 5 > available
    }
}
