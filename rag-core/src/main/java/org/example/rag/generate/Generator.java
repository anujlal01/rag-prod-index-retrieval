package org.example.rag.generate;

/**
 * Stage 11 (generation): produce the final grounded answer text from a fully-built prompt.
 *
 * <p>This is intentionally a one-method abstraction. By the time a prompt reaches a {@code Generator},
 * every decision that makes the answer trustworthy — which chunks were selected, how they were
 * numbered, and the rules forbidding outside knowledge and requiring {@code [n]} citations — has
 * already been baked into the prompt string by the grounding stage. The generator just executes it.
 *
 * <p>Two implementations: {@link ClaudeGenerator} (real LLM via Anthropic) and
 * {@link TemplateGenerator} (deterministic, network-free, for offline mode and tests).
 */
public interface Generator {
    /**
     * Turns a fully-assembled grounded prompt into answer text (with inline {@code [n]} markers).
     *
     * @param prompt the complete prompt, including system rules, the numbered context, and the question
     * @return the generated answer text
     */
    String generate(String prompt);
}
