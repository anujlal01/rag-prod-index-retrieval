package org.example.rag.chunk;

import org.example.rag.model.Chunk;
import org.example.rag.model.RagDocument;

import java.util.List;

/**
 * Stage 3 of indexing: splits a clean normalized {@link RagDocument} into smaller,
 * logically coherent {@link Chunk} units suitable for embedding extraction and vector database storage.
 */
public interface Chunker {
    
    /**
     * Splits the given document into a list of chunks based on a specific partitioning strategy.
     *
     * @param doc The source document containing cleaned text and metadata.
     * @return List of Chunks, each stamped with source document details and positional offsets.
     */
    List<Chunk> chunk(RagDocument doc);
}

