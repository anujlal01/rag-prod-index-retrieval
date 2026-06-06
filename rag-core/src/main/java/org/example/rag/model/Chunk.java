package org.example.rag.model;

import java.util.Map;

/**
 * One retrieval unit: the atomic piece of text that gets embedded, indexed, retrieved, and cited.
 *
 * <p>A {@link RagDocument} is split by a chunker into many {@code Chunk}s. Each chunk is what the
 * vector store actually holds, what the retriever scores, and what a citation ultimately points to.
 *
 * <p><b>Why the id is deterministic:</b> {@code id} is built as {@code {docId}#{index}}
 * (see {@link #chunkId}). Because it is derived from the document id and the chunk's positional
 * index rather than a random UUID, re-ingesting the same document produces the same ids — so the
 * vector store <em>overwrites</em> the previous version of each chunk instead of accumulating
 * duplicates. (This is also what creates the "orphan chunk" case the FreshnessFilter handles: if a
 * new version has fewer chunks, the old high-index ids are never overwritten.)
 *
 * @param id       deterministic chunk id, "{docId}#{index}" — stable across re-ingestion
 * @param docId    id of the parent document this chunk came from
 * @param title    human-readable title carried from the parent document (used in citations)
 * @param source   provenance string — the URL or file path the document came from
 * @param index    0-based position of this chunk within its parent document
 * @param text     the chunk's text content — the thing that gets embedded and shown to the LLM
 * @param metadata key/value tags carried down from the document plus chunk-level stamps
 *                 (e.g. {@code chunker}, {@code doc_key}, {@code version}, {@code deprecated},
 *                 and any access-control tags used for query-time filtering)
 */
public record Chunk(
        String id,
        String docId,
        String title,
        String source,
        int index,
        String text,
        Map<String, String> metadata
) {
    /**
     * Builds the deterministic chunk id from a document id and the chunk's index.
     * Keeping this in one place guarantees ingestion and any id-based lookup agree on the format.
     *
     * @param docId parent document id
     * @param index 0-based chunk position within the document
     * @return the canonical chunk id, e.g. {@code "wiki:RAG#3"}
     */
    public static String chunkId(String docId, int index) {
        return docId + "#" + index;
    }
}
