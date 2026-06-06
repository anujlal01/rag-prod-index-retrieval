package org.example.rag.serve.dto;

import java.util.List;

/**
 * Response for {@code /ask}: the grounded answer plus the sources it cited and the chunks it was
 * given as context (so a client can show the answer and let the user verify it).
 *
 * @param query     the question asked
 * @param answer    the generated answer text, with inline [n] citation markers
 * @param citations the sources actually referenced by those markers
 * @param context   the chunks that were provided to the model as context
 */
public record AskResponse(String query, String answer, List<CitationDto> citations, List<ChunkHit> context) {}
