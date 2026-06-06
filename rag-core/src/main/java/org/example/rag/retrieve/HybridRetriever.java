package org.example.rag.retrieve;

import org.example.rag.embed.EmbeddingProvider;
import org.example.rag.model.RetrievedChunk;
import org.example.rag.store.VectorStore;

import java.util.List;
import java.util.Map;

/**
 * The query-side retriever. It embeds the query into a dense vector and asks the {@link VectorStore}
 * for the most relevant chunks. The store does the actual search and, in hybrid mode, the fusion of
 * the dense and sparse legs — so this class is thin on purpose.
 *
 * <p><b>Mode is config-driven.</b> The same {@code hybridSearch} store call supports both modes:
 * <ul>
 *   <li>{@link Mode#HYBRID} — the store runs dense kNN and BM25 keyword search and fuses them (RRF).</li>
 *   <li>{@link Mode#DENSE} — the store runs dense kNN only (the query text is still passed but the
 *       store's dense-only path ignores the sparse leg).</li>
 * </ul>
 * Switching mode requires no re-indexing because indexing stores everything both modes need.
 */
public class HybridRetriever implements Retriever {

    /** Retrieval strategy, chosen by configuration (RAG_RETRIEVAL_MODE). */
    public enum Mode { DENSE, HYBRID }

    private final EmbeddingProvider embedder;
    private final VectorStore store;
    private final Mode mode;

    public HybridRetriever(EmbeddingProvider embedder, VectorStore store, Mode mode) {
        this.embedder = embedder;
        this.store = store;
        this.mode = mode;
    }

    @Override
    public List<RetrievedChunk> retrieve(String query, Map<String, String> filter, int topK) {
        // Embed the query with the SAME model used at indexing time, so the vectors are comparable.
        float[] denseQuery = embedder.embed(query);

        // In DENSE mode we pass an empty query text so the store skips/keyword-neutralizes the sparse
        // leg; in HYBRID mode we pass the real query text so the store runs BM25 and fuses with RRF.
        String textForSparse = (mode == Mode.HYBRID) ? query : "";
        return store.hybridSearch(textForSparse, denseQuery, topK, filter);
    }
}
