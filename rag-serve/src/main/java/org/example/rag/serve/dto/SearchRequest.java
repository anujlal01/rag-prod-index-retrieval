package org.example.rag.serve.dto;

import java.util.Map;

/**
 * Request body for {@code /search} and {@code /ask}.
 *
 * @param query  the user question (required)
 * @param filter optional exact key=value metadata constraints (e.g. {"tenant":"acme"} for access
 *               control, or {"source_type":"pdf"}); may be null/empty
 */
public record SearchRequest(String query, Map<String, String> filter) {}
