package org.example.rag.model;

/**
 * A {@link Chunk} paired with the score that ranked it at some stage of the query pipeline.
 *
 * <p>The meaning of {@code score} deliberately changes as the chunk flows through the pipeline:
 * it starts as a cosine/BM25 similarity from the store, becomes a fused RRF score after the
 * {@code RrfMerger}, then a reranker relevance score after reranking. Each stage overwrites it via
 * {@link #withScore} rather than mutating the chunk, keeping the record immutable.
 *
 * @param chunk the underlying chunk
 * @param score the relevance score assigned by the most recent stage
 */
public record RetrievedChunk(Chunk chunk, double score) {
    /**
     * Returns a copy of this retrieved chunk carrying a new score, leaving the original untouched.
     * Used by the merger and rerankers to re-stamp relevance without rebuilding the whole chunk.
     *
     * @param newScore the replacement score
     * @return a new {@code RetrievedChunk} with the same chunk and the new score
     */
    public RetrievedChunk withScore(double newScore) {
        return new RetrievedChunk(chunk, newScore);
    }
}
