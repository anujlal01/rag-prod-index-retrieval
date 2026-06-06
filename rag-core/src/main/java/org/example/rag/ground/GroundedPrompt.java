package org.example.rag.ground;

/**
 * Stage 11: Prompt engineering template generator.
 * Builds the final structured prompt that forces the LLM generator to construct answers
 * strictly grounded on the supplied numeric contexts, append citation indicators, and abstain
 * when the context contains insufficient data to construct a valid response.
 */
public class GroundedPrompt {

    /**
     * Formats system instructions, context block, and target question into the finalized system prompt.
     *
     * @param query           User's input question.
     * @param numberedContext Structured citable text block.
     * @return Formatted prompt string for the LLM.
     */
    public String build(String query, String numberedContext) {
        return """
               You are a careful assistant answering strictly from the CONTEXT below.

               Rules:
               - Use ONLY information in the CONTEXT. Do not use outside knowledge.
               - Cite the source of every claim with its bracket marker, e.g. [1], [2].
               - If the CONTEXT does not contain the answer, reply exactly:
                 "I don't have enough information in the provided sources to answer that."
               - Be concise.

               CONTEXT:
               %s

               QUESTION: %s

               ANSWER (with [n] citations):""".formatted(numberedContext, query);
    }
}

