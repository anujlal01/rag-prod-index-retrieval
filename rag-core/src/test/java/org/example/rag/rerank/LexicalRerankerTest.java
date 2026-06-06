package org.example.rag.rerank;

import org.example.rag.model.Chunk;
import org.example.rag.model.RetrievedChunk;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies the offline reranker reorders by query overlap and truncates to topN. */
class LexicalRerankerTest {

    private final LexicalReranker reranker = new LexicalReranker();

    private RetrievedChunk rc(String id, String text) {
        return new RetrievedChunk(new Chunk(id, "d", "T", "s", 0, text, Map.of()), 0.0);
    }

    @Test
    void test_rerank_putsMostRelevantFirst() {
        List<RetrievedChunk> candidates = List.of(
                rc("off", "completely unrelated content about cooking"),
                rc("on", "reciprocal rank fusion combines ranked lists"));
        List<RetrievedChunk> out = reranker.rerank("reciprocal rank fusion", candidates, 2);
        assertEquals("on", out.get(0).chunk().id()); // best overlap ranked first
    }

    @Test
    void test_rerank_truncatesToTopN() {
        List<RetrievedChunk> candidates = List.of(
                rc("a", "alpha term"), rc("b", "beta term"), rc("c", "gamma term"));
        assertEquals(1, reranker.rerank("term", candidates, 1).size());
    }
}
