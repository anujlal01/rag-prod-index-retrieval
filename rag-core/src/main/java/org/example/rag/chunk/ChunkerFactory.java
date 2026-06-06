package org.example.rag.chunk;

/**
 * Factory class responsible for creating chunker implementations.
 * Configures the chunkers with default parameters suitable for standard RAG tasks.
 */
public class ChunkerFactory {

    /**
     * Resolves the ChunkerType and returns the corresponding configured Chunker.
     *
     * @param type Chunker strategy choice.
     * @return Chunker configured with default threshold/window limits.
     */
    public Chunker create(ChunkerType type) {
        return switch (type) {
            // Instantiate fixed chunker with 220 words target window and 40 words overlap
            case FIXED -> FixedSizeChunker.defaults();
            // Instantiate semantic chunker with 200 words soft limit and 40 words merge threshold
            case SEMANTIC -> SemanticChunker.defaults();
        };
    }
}

