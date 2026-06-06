package org.example.rag.dedup;

import org.example.rag.model.Chunk;
import org.example.rag.model.RetrievedChunk;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies near-duplicate removal keeps the first (highest-ranked) copy and respects the threshold. */
class DeduplicatorTest {

    private RetrievedChunk rc(String id, String text, double score) {
        return new RetrievedChunk(new Chunk(id, "d", "T", "s", 0, text, Map.of()), score);
    }

    @Test
    void test_dedup_dropsNearDuplicateKeepsFirst() {
        // Two near-identical chunks; the first (already higher-ranked) survives, the echo is dropped.
        List<RetrievedChunk> in = List.of(
                rc("a", "reciprocal rank fusion combines ranked lists by position", 0.9),
                rc("b", "reciprocal rank fusion combines ranked lists by position too", 0.8),
                rc("c", "vector databases store embeddings for nearest neighbour search", 0.7));
        List<RetrievedChunk> out = new Deduplicator(0.6).dedup(in);
        assertEquals(2, out.size());
        assertEquals("a", out.get(0).chunk().id()); // best copy of the dup pair kept
        assertEquals("c", out.get(1).chunk().id());
    }

    @Test
    void test_dedup_keepsDistinctChunks() {
        // Distinct content is all kept.
        List<RetrievedChunk> in = List.of(
                rc("a", "alpha beta gamma", 0.9),
                rc("b", "delta epsilon zeta", 0.8));
        assertEquals(2, new Deduplicator(0.85).dedup(in).size());
    }

    @Test
    void test_dedup_rejectsBadThreshold() {
        // Boundary: threshold must be within [0,1].
        assertThrows(IllegalArgumentException.class, () -> new Deduplicator(1.5));
    }
}
