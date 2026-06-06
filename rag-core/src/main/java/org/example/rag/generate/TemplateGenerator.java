package org.example.rag.generate;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A network-free {@link Generator} for {@code --offline} mode and tests. It calls no LLM.
 *
 * <p>Instead it parses the numbered context blocks back out of the prompt, takes the first sentence
 * of each, and stitches them into a deterministic, citation-bearing "answer". That lets the entire
 * query path (retrieve -> rerank -> dedup -> ground -> generate -> cite) run end-to-end and be
 * asserted on in tests with zero API keys, while still exercising the citation-extraction logic.
 */
public class TemplateGenerator implements Generator {

    // Matches one numbered context block: "[n] (Title)\n<body up to the next blank-line-[ or end>".
    // Group 1 = marker number, group 2 = title, group 3 = body. DOTALL lets the body span newlines.
    private static final Pattern BLOCK =
            Pattern.compile("\\[(\\d+)] \\(([^)]*)\\)\\n(.+?)(?=\\n\\n\\[|$)", Pattern.DOTALL);

    @Override
    public String generate(String prompt) {
        // Pull just the CONTEXT section out of the full prompt.
        String context = extractContext(prompt);
        Matcher m = BLOCK.matcher(context);
        StringBuilder answer = new StringBuilder("Based on the sources: ");
        boolean found = false;
        // For each context block, emit its first sentence followed by the matching [n] marker.
        while (m.find()) {
            found = true;
            String marker = m.group(1);
            String body = m.group(3).strip();
            answer.append(firstSentence(body)).append(" [").append(marker).append("]. ");
        }
        // If there were no blocks, mirror the grounded prompt's required abstention string.
        if (!found) {
            return "I don't have enough information in the provided sources to answer that.";
        }
        return answer.toString().strip();
    }

    /** Slices out the text between the "CONTEXT:" and "QUESTION:" markers the grounded prompt inserts. */
    private String extractContext(String prompt) {
        int start = prompt.indexOf("CONTEXT:");
        int end = prompt.indexOf("QUESTION:");
        if (start < 0 || end < 0) return "";
        return prompt.substring(start + "CONTEXT:".length(), end).strip();
    }

    /** Returns the first sentence of a body (up to the first ./!/?), or the whole text if none is found. */
    private String firstSentence(String text) {
        Matcher m = Pattern.compile("(.+?[.!?])(\\s|$)").matcher(text);
        return m.find() ? m.group(1).strip() : text.strip();
    }
}
