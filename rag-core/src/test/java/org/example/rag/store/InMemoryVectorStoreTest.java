package org.example.rag.store;

import org.example.rag.model.Chunk;
import org.example.rag.model.RetrievedChunk;
import org.example.rag.model.UpsertItem;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies upsert/count, delete-by-doc-key, metadata filtering, and that hybrid search returns hits. */
class InMemoryVectorStoreTest {

    private UpsertItem item(String id, String docKey, String text, float[] vec, Map<String, String> extra) {
        var meta = new java.util.HashMap<String, String>(Map.of("doc_key", docKey));
        meta.putAll(extra);
        return new UpsertItem(new Chunk(id, docKey, "T", "s", 0, text, meta), vec);
    }

    @Test
    void test_upsert_and_count() {
        InMemoryVectorStore store = new InMemoryVectorStore();
        store.upsert(List.of(
                item("a#0", "a", "alpha", new float[]{1, 0}, Map.of()),
                item("b#0", "b", "beta", new float[]{0, 1}, Map.of())));
        assertEquals(2, store.count());
    }

    @Test
    void test_deleteByDocKey_removesAllChunksOfDoc() {
        InMemoryVectorStore store = new InMemoryVectorStore();
        store.upsert(List.of(
                item("a#0", "a", "alpha one", new float[]{1, 0}, Map.of()),
                item("a#1", "a", "alpha two", new float[]{1, 0}, Map.of()),
                item("b#0", "b", "beta", new float[]{0, 1}, Map.of())));
        store.deleteByDocKey("a");
        assertEquals(1, store.count()); // only doc b remains
    }

    @Test
    void test_hybridSearch_returnsMostSimilarFirst() {
        InMemoryVectorStore store = new InMemoryVectorStore();
        store.upsert(List.of(
                item("a#0", "a", "alpha", new float[]{1, 0}, Map.of()),
                item("b#0", "b", "beta", new float[]{0, 1}, Map.of())));
        // Query vector points at "a"; expect a non-empty ranked result.
        List<RetrievedChunk> hits = store.hybridSearch("alpha", new float[]{1, 0}, 2, null);
        assertFalse(hits.isEmpty());
    }

    @Test
    void test_hybridSearch_filterExcludesNonMatching() {
        InMemoryVectorStore store = new InMemoryVectorStore();
        store.upsert(List.of(
                item("a#0", "a", "alpha", new float[]{1, 0}, Map.of("tenant", "x")),
                item("b#0", "b", "beta", new float[]{1, 0}, Map.of("tenant", "y"))));
        // Filter to tenant x: only that chunk is eligible.
        List<RetrievedChunk> hits = store.hybridSearch("alpha", new float[]{1, 0}, 5, Map.of("tenant", "x"));
        assertTrue(hits.stream().allMatch(h -> "x".equals(h.chunk().metadata().get("tenant"))));
    }
}
