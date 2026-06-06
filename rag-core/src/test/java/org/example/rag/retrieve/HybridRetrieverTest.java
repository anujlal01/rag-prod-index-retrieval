package org.example.rag.retrieve;

import org.example.rag.embed.HashingEmbeddingProvider;
import org.example.rag.model.Chunk;
import org.example.rag.model.RetrievedChunk;
import org.example.rag.model.UpsertItem;
import org.example.rag.store.InMemoryVectorStore;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies the retriever returns ranked results in both DENSE and HYBRID modes. */
class HybridRetrieverTest {

    private InMemoryVectorStore seededStore(HashingEmbeddingProvider embedder) {
        InMemoryVectorStore store = new InMemoryVectorStore();
        store.upsert(List.of(
                upsert(embedder, "rag#0", "rag", "retrieval augmented generation combines search and an LLM"),
                upsert(embedder, "vec#0", "vec", "a vector database stores embeddings for nearest neighbour search"),
                upsert(embedder, "rrf#0", "rrf", "reciprocal rank fusion merges ranked lists by position")));
        return store;
    }

    private UpsertItem upsert(HashingEmbeddingProvider e, String id, String docKey, String text) {
        Map<String, String> meta = new HashMap<>();
        meta.put("doc_key", docKey);
        return new UpsertItem(new Chunk(id, docKey, docKey, "s", 0, text, meta), e.embed(text));
    }

    @Test
    void test_retrieve_hybridReturnsResults() {
        HashingEmbeddingProvider embedder = new HashingEmbeddingProvider(128);
        HybridRetriever r = new HybridRetriever(embedder, seededStore(embedder), HybridRetriever.Mode.HYBRID);
        List<RetrievedChunk> hits = r.retrieve("what is reciprocal rank fusion", null, 3);
        assertFalse(hits.isEmpty());
    }

    @Test
    void test_retrieve_denseReturnsResults() {
        HashingEmbeddingProvider embedder = new HashingEmbeddingProvider(128);
        HybridRetriever r = new HybridRetriever(embedder, seededStore(embedder), HybridRetriever.Mode.DENSE);
        List<RetrievedChunk> hits = r.retrieve("vector database embeddings", null, 3);
        assertFalse(hits.isEmpty());
    }

    @Test
    void test_retrieve_respectsTopK() {
        HashingEmbeddingProvider embedder = new HashingEmbeddingProvider(128);
        HybridRetriever r = new HybridRetriever(embedder, seededStore(embedder), HybridRetriever.Mode.HYBRID);
        assertTrue(r.retrieve("search", null, 2).size() <= 2);
    }
}
