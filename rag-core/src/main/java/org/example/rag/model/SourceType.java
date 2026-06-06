package org.example.rag.model;

/**
 * The kind of source a document was ingested from.
 *
 * <p>Used both as a routing key in {@link org.example.rag.ingest.ParserFactory#forType} (to pick the
 * matching parser) and as a {@code source_type} metadata tag on every chunk, which means it can also
 * be used as a query-time metadata filter (e.g. restrict retrieval to {@code source_type=wikipedia}).
 */
public enum SourceType {
    /** Local plain-text or markdown files (.txt / .md). */
    TEXT,
    /** Local PDF files, parsed with Apache PDFBox (no OCR). */
    PDF,
    /** Wikipedia articles fetched via the MediaWiki REST API. */
    WIKIPEDIA
}
