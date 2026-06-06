package org.example.rag.store;

import org.example.rag.model.RetrievedChunk;
import org.example.rag.model.UpsertItem;

import java.util.List;
import java.util.Map;

/**
 * The vector store abstraction. Unlike the reference version (which exposed dense and sparse legs
 * separately and fused them in application code), this interface exposes a single
 * {@link #hybridSearch} call, because the backing engine (Qdrant) performs dense + sparse retrieval
 * and Reciprocal Rank Fusion <b>server-side</b> in one request. The sparse leg is BM25 computed by
 * the engine with built-in IDF, so there is no client-side fitting and incremental indexing is correct.
 *
 * <p>Two new capabilities the production pipeline needs:
 * <ul>
 *   <li>{@link #deleteByDocKey} — on document update we delete all of a document's chunks then
 *       re-insert, which is simpler and more correct than overwrite-by-index (no orphan chunks).</li>
 *   <li>{@link #ensureCollection} — idempotent schema/collection setup at startup.</li>
 * </ul>
 *
 * Keeping this interface clean is what makes the store swappable (Qdrant today, Elasticsearch or
 * Pinecone tomorrow) without touching ingestion, retrieval, serving, or eval.
 */
public interface VectorStore {

    /** Idempotently create the collection/index with the expected dense dimension and sparse config. */
    void ensureCollection(int denseDimension);

    /** Insert or replace a batch of chunks (by chunk id). Called in small batches by the ingestion job. */
    void upsert(List<UpsertItem> items);

    /** Delete every chunk belonging to a document. Used before re-inserting an updated document. */
    void deleteByDocKey(String docKey);

    /**
     * One hybrid query: dense kNN + sparse BM25, fused with RRF server-side.
     *
     * @param queryText  raw user query — used for the BM25 leg (engine encodes it)
     * @param denseQuery the query's dense embedding — used for the kNN leg
     * @param topK       number of fused results to return
     * @param filter     exact key=value metadata constraints (tenant/ACL, source_type, ...), applied before scoring
     */
    List<RetrievedChunk> hybridSearch(String queryText, float[] denseQuery, int topK, Map<String, String> filter);

    /** Total chunks in the store. */
    long count();

    /** Release resources (connections). */
    void close();
}
