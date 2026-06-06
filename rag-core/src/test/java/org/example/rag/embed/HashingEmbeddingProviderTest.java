package org.example.rag.embed;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies the offline embedder is deterministic, correctly dimensioned, and unit-normalized. */
class HashingEmbeddingProviderTest {

    @Test
    void test_embed_isDeterministic() {
        // Same text -> identical vector (required so tests and offline runs are repeatable).
        HashingEmbeddingProvider p = new HashingEmbeddingProvider(64);
        assertArrayEquals(p.embed("retrieval augmented generation"),
                          p.embed("retrieval augmented generation"));
    }

    @Test
    void test_embed_dimensionMatchesConfig() {
        // The vector length equals the configured dimension.
        HashingEmbeddingProvider p = new HashingEmbeddingProvider(128);
        assertEquals(128, p.embed("hello world").length);
        assertEquals(128, p.dimension());
    }

    @Test
    void test_embed_isUnitNormalized() {
        // L2 norm should be ~1 so cosine similarity behaves.
        float[] v = new HashingEmbeddingProvider(64).embed("vector search hybrid retrieval");
        double sumSq = 0;
        for (float x : v) sumSq += x * x;
        assertEquals(1.0, Math.sqrt(sumSq), 1e-5);
    }

    @Test
    void test_embedAll_matchesIndividualEmbed() {
        // Batch embedding equals embedding each text individually.
        HashingEmbeddingProvider p = new HashingEmbeddingProvider(64);
        List<float[]> batch = p.embedAll(List.of("a b c", "d e f"));
        assertEquals(2, batch.size());
        assertArrayEquals(p.embed("a b c"), batch.get(0));
    }
}
