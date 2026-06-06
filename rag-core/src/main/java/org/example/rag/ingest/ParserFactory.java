package org.example.rag.ingest;

import org.example.rag.model.SourceType;

/**
 * Factory class responsible for routing and instantiating the correct {@link Parser} implementation
 * depending on a locator string suffix/pattern or an explicit {@link SourceType}.
 */
public class ParserFactory {

    /**
     * Inspects the structure of the locator string (such as URLs or file extensions)
     * and maps it to the appropriate parser instance.
     *
     * @param locator Path, URL, or string locator.
     * @return Resolved Parser instance (WikipediaParser, PdfParser, or default TextParser).
     */
    public Parser forLocator(String locator) {
        String lower = locator.toLowerCase();
        // Route to Wikipedia API parser if url matches wikipedia.org
        if (lower.contains("wikipedia.org/wiki/")) {
            return new WikipediaParser();
        }
        // Route to PDFbox parser if path matches .pdf extension
        if (lower.endsWith(".pdf")) {
            return new PdfParser();
        }
        // Default parser for raw text or markdown (.md / .txt)
        return new TextParser();
    }

    /**
     * Maps an explicit SourceType enumeration directly to a parser instance.
     *
     * @param type Explicit source type.
     * @return Instantiated parser matching the type.
     */
    public Parser forType(SourceType type) {
        return switch (type) {
            case WIKIPEDIA -> new WikipediaParser();
            case PDF -> new PdfParser();
            case TEXT -> new TextParser();
        };
    }
}

