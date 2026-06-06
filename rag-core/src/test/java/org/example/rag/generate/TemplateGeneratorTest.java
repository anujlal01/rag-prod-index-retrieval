package org.example.rag.generate;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Verifies the offline generator builds a cited answer from context and abstains when there is none. */
class TemplateGeneratorTest {

    private final TemplateGenerator generator = new TemplateGenerator();

    @Test
    void test_generate_producesCitedAnswerFromContext() {
        String prompt = """
                Some rules here.
                CONTEXT:
                [1] (Alpha)
                Alpha is the first concept. It matters.

                QUESTION: explain alpha
                """;
        String answer = generator.generate(prompt);
        assertTrue(answer.contains("[1]"));         // carries the citation marker
        assertTrue(answer.toLowerCase().contains("alpha"));
    }

    @Test
    void test_generate_abstainsWhenNoContext() {
        String prompt = "CONTEXT:\n\nQUESTION: anything";
        String answer = generator.generate(prompt);
        // Mirrors the required abstention string when there are no sources.
        assertTrue(answer.toLowerCase().contains("don't have enough information"));
    }
}
