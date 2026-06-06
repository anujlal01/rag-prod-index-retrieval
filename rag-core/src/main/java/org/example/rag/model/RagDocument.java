package org.example.rag.model;

import java.util.Map;

/**
 * A single source document <em>after</em> parsing and normalization but <em>before</em> chunking.
 *
 * <p>This is the uniform internal shape every parser (text, PDF, Wikipedia) produces, so that
 * everything downstream — normalize, chunk, embed, index — never has to know or care which kind of
 * source the text originally came from. It is an immutable {@code record}; the ingestion pipeline
 * builds a fresh copy with the cleaned text after normalization rather than mutating in place.
 *
 * @param id       stable document id, typically derived from the source locator
 *                 (e.g. {@code "wiki:RAG"}, {@code "pdf:handbook"}, {@code "text:notes"})
 * @param title    human-readable title (shown in citations)
 * @param source   where it came from — a URL or absolute file path
 * @param type     the {@link SourceType} (TEXT, PDF, WIKIPEDIA)
 * @param text     the cleaned, normalized text body
 * @param metadata extra key/values carried down to every chunk produced from this document —
 *                 includes {@code doc_key} and {@code version} for freshness tracking, and is the
 *                 natural place to stamp permission/tenant tags for query-time access control
 */
public record RagDocument(
        String id,
        String title,
        String source,
        SourceType type,
        String text,
        Map<String, String> metadata
) {}
