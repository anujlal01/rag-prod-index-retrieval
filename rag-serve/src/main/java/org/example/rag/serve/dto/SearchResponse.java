package org.example.rag.serve.dto;

import java.util.List;

/** Response for {@code /search}: the ranked chunks, no generated answer. */
public record SearchResponse(String query, List<ChunkHit> hits) {}
