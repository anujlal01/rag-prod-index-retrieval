package org.example.rag.eval;

import java.util.List;

/**
 * One labeled evaluation example: a question paired with the ids of the chunks/documents that are
 * the correct sources for it. The harness checks whether retrieval surfaces these, and how highly.
 *
 * <p>{@code relevantIds} are matched against retrieved chunk ids OR their {@code doc_key}, so labels
 * can be written at either chunk or document granularity.
 *
 * @param query       the test question
 * @param relevantIds ids (chunk ids or doc keys) considered correct answers for this query
 * @param filter      optional metadata filter to apply for this case (e.g. a tenant); may be null
 */
public record EvalCase(String query, List<String> relevantIds, java.util.Map<String, String> filter) {}
