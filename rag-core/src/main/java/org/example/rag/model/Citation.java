package org.example.rag.model;

/**
 * One numbered source the model was allowed to cite, i.e. the mapping behind an inline {@code [n]} marker.
 *
 * <p>The {@code CitationBuilder} assigns each chunk placed in the prompt a 1-based {@code marker}
 * and records a {@code Citation} so every bracketed number in the generated answer can be traced
 * back to a concrete chunk, its title, and its source — the basis for an auditable, grounded answer.
 *
 * @param marker  the 1-based number used inline in the answer, e.g. {@code 1} for "[1]"
 * @param title   the source document's title (shown to the user)
 * @param source  the source URL or file path
 * @param chunkId the id of the exact chunk this marker refers to
 */
public record Citation(int marker, String title, String source, String chunkId) {}
