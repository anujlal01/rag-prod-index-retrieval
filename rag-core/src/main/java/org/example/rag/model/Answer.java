package org.example.rag.model;

import java.util.List;

/**
 * The final, grounded answer returned by {@link org.example.rag.pipeline.QueryPipeline#ask}.
 *
 * <p>It is more than a string: it carries everything a caller needs to display the answer, show its
 * sources, and audit it. Note the distinction between {@code citations} and {@code used} —
 * {@code used} is everything the model was <em>given</em> (the full grounded context), while
 * {@code citations} is the subset the model actually <em>referenced</em> with a {@code [n]} marker.
 * Keeping both lets a UI contrast "what it could see" against "what it cited."
 *
 * @param text       the generated answer text, with inline {@code [n]} citation markers
 * @param citations  the sources actually referenced by markers in {@code text}
 * @param used        the chunks that were placed into the prompt as context
 */
public record Answer(String text, List<Citation> citations, List<RetrievedChunk> used) {}
