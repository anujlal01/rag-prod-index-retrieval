package org.example.rag.ingest;

import org.example.rag.model.RagDocument;

/**
 * Stage 1 of indexing: turn a source locator (e.g. file path, Wikipedia URL) into a structured {@link RagDocument}.
 * Individual parser implementations handle format-specific parsing details (such as PDF text extraction).
 */
public interface Parser {
    
    /**
     * Parses the content at the given locator and constructs a RagDocument representation.
     *
     * @param locator The address, path, or URL of the target document source.
     * @return Structured RagDocument with text and metadata extracted.
     * @throws Exception If fetching or parsing fails.
     */
    RagDocument parse(String locator) throws Exception;
}

