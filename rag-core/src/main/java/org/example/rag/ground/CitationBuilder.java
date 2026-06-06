package org.example.rag.ground;

import org.example.rag.model.Citation;
import org.example.rag.model.RetrievedChunk;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Stage 10: Formats the final, selected chunks into a numbered, citable context block,
 * and validates that the citations produced by the language model correspond exactly to
 * the sources provided.
 */
public class CitationBuilder {

    // Regex pattern matching inline citation markers like [1], [2], [15]
    private static final Pattern MARKER = Pattern.compile("\\[(\\d+)]");

    /** Represents a consolidated numbered context block and its corresponding list of Citation items. */
    public record Context(String text, List<Citation> citations) {}

    /**
     * Formats chunks into a single numbered text block (e.g. "[1] (Title)\n passage text...")
     * and maps each chunk to a formal {@link Citation} model instance.
     *
     * @param chunks Top-N retrieved and deduplicated chunks.
     * @return Context record containing the formatted string and list of citations.
     */
    public Context build(List<RetrievedChunk> chunks) {
        StringBuilder sb = new StringBuilder();
        List<Citation> citations = new ArrayList<>();
        for (int i = 0; i < chunks.size(); i++) {
            // Markers are 1-based index (e.g., [1] instead of [0])
            int marker = i + 1;
            var c = chunks.get(i).chunk();
            citations.add(new Citation(marker, c.title(), c.source(), c.id()));
            
            // Append formatted block segment
            sb.append('[').append(marker).append("] (").append(c.title()).append(")\n")
              .append(c.text().strip()).append("\n\n");
        }
        return new Context(sb.toString().strip(), citations);
    }

    /**
     * Inspects the LLM generated answer text and isolates the subset of citations
     * whose [n] numeric markers were actually referenced.
     *
     * @param answer    LLM generated response text.
     * @param available List of Citations that were injected into the prompt.
     * @return List of actually utilized Citations.
     */
    public List<Citation> usedIn(String answer, List<Citation> available) {
        List<Citation> used = new ArrayList<>();
        Matcher m = MARKER.matcher(answer);
        // Use a LinkedHashSet to preserve extraction order and automatically deduplicate references
        java.util.Set<Integer> seen = new java.util.LinkedHashSet<>();
        while (m.find()) {
            seen.add(Integer.parseInt(m.group(1)));
        }
        for (int marker : seen) {
            available.stream()
                     .filter(c -> c.marker() == marker)
                     .findFirst()
                     .ifPresent(used::add);
        }
        return used;
    }

    /**
     * Faithfulness validator. Checks if the answer contains at least one valid citation
     * and does not reference any hallucinated markers that were not in the provided source lists.
     *
     * @param answer    LLM generated response text.
     * @param available List of Citations that were injected into the prompt.
     * @return True if the answer is grounded and contains no hallucinated markers.
     */
    public boolean isGrounded(String answer, List<Citation> available) {
        Matcher m = MARKER.matcher(answer);
        boolean any = false;
        int max = available.size();
        while (m.find()) {
            any = true;
            int marker = Integer.parseInt(m.group(1));
            // Return false if marker is out of range (indicating a hallucination)
            if (marker < 1 || marker > max) return false;
        }
        return any;
    }
}

