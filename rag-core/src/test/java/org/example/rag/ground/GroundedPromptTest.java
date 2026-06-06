package org.example.rag.ground;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Verifies the grounded prompt embeds the context, the question, and the grounding rules. */
class GroundedPromptTest {

    private final GroundedPrompt prompt = new GroundedPrompt();

    @Test
    void test_build_containsContextAndQuestion() {
        String p = prompt.build("What is RAG?", "[1] (Title)\nsome context");
        assertTrue(p.contains("CONTEXT:"));
        assertTrue(p.contains("QUESTION:"));
        assertTrue(p.contains("What is RAG?"));
        assertTrue(p.contains("some context"));
    }

    @Test
    void test_build_includesGroundingRules() {
        // The prompt must instruct the model to use only the context.
        String p = prompt.build("q", "ctx");
        assertTrue(p.toUpperCase().contains("ONLY"));
    }
}
