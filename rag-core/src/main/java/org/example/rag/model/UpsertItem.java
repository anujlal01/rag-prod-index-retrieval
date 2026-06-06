package org.example.rag.model;

/**
 * A chunk plus its dense embedding, ready to write to the {@link org.example.rag.store.VectorStore}.
 *
 * <p>Note there is no sparse vector here: in the production design the engine (Qdrant) computes the
 * BM25 sparse representation from the chunk text on its side using built-in IDF, so the application
 * only has to supply the dense vector. This is the change that removes client-side BM25 fitting.
 *
 * @param chunk the chunk being indexed (text + metadata)
 * @param dense the dense embedding of the chunk text
 */
public record UpsertItem(Chunk chunk, float[] dense) {}
