package org.example.rag.dedup;

import org.example.rag.model.RetrievedChunk;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Stage 9: Drops near-duplicate chunks so the limited LLM context window isn't wasted
 * repeating the same facts.
 *
 * <p><b>Methodology:</b>
 * Walks the pre-sorted ranked list top-down, keeping a chunk only if its Jaccard similarity score
 * (token intersection over union) is strictly below the {@code similarityThreshold} relative to all
 * previously kept chunks.
 *
 * <p>Because the list is walked in order of rank relevance, the highest scoring representative of
 * each duplicate cluster is preserved while redundant follow-up passages are omitted.
 */
public record Deduplicator(double similarityThreshold) {

    /** Validates similarity threshold range. */
    public Deduplicator {
        if (similarityThreshold < 0 || similarityThreshold > 1)
            throw new IllegalArgumentException("threshold must be in [0,1]");
    }

    /** Returns a default Deduplicator with a 0.85 Jaccard similarity cutoff. */
    public static Deduplicator defaults() { return new Deduplicator(0.85); }

    /**
     * Walks the ranked list and filters out redundant chunks.
     *
     * @param ranked Candidates list sorted by relevance.
     * @return Deduplicated list of candidates.
     */
    public List<RetrievedChunk> dedup(List<RetrievedChunk> ranked) {
        List<RetrievedChunk> kept = new ArrayList<>();
        List<Set<String>> keptTokens = new ArrayList<>();
        
        for (RetrievedChunk rc : ranked) {
            Set<String> toks = tokens(rc.chunk().text());
            boolean duplicate = false;
            
            // Check similarity against all chunks we have decided to keep so far
            for (Set<String> seen : keptTokens) {
                if (jaccard(toks, seen) >= similarityThreshold) {
                    duplicate = true;
                    break;
                }
            }
            // Keep the chunk if it is sufficiently unique
            if (!duplicate) {
                kept.add(rc);
                keptTokens.add(toks);
            }
        }
        return kept;
    }

    /**
     * Calculates the Jaccard similarity score between two token sets.
     * Score ranges between 0.0 (fully disjoint) and 1.0 (exactly identical token sets).
     */
    private double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) return 0;
        
        // Calculate intersection: A ∩ B
        Set<String> inter = new HashSet<>(a);
        inter.retainAll(b);
        
        // Calculate union: A ∪ B
        Set<String> union = new HashSet<>(a);
        union.addAll(b);
        
        // Return ratio: size(Intersection) / size(Union)
        return (double) inter.size() / union.size();
    }

    /** Tokenizes, lowercases, and strips punctuation from a string to form a bag of words. */
    private Set<String> tokens(String s) {
        return new HashSet<>(Arrays.asList(
                s.toLowerCase().replaceAll("[^a-z0-9\\s]", " ").trim().split("\\s+")));
    }
}

