package org.example.rag.serve.dto;

/**
 * A single retrieved chunk in an API response — a flattened, client-friendly view of an internal
 * retrieved chunk (we do not leak internal types over the wire).
 *
 * @param chunkId the chunk id
 * @param title   the source document title
 * @param source  the source URL or path
 * @param score   the relevance score from the final ranking stage
 * @param text    the chunk text
 */
public record ChunkHit(String chunkId, String title, String source, double score, String text) {}
