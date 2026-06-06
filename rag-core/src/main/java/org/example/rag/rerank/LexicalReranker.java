package org.example.rag.rerank;

import org.example.rag.model.RetrievedChunk;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A network-free reranker used for --offline mode and testing.
 * Scores candidates by calculating the token overlap (Jaccard similarity coefficient)
 * between the query and each chunk's text.
 *
 * <p>While simple and non-semantic, it is fully deterministic, requires zero cloud credentials,
 * and allows verification that the pipeline correctly re-orders and truncates results during local runs.
 */
public class LexicalReranker implements Reranker {

    @Override
    public List<RetrievedChunk> rerank(String query, List<RetrievedChunk> candidates, int topN) {
        // Tokenize query into a set of lowercased words
        Set<String> q = tokens(query);
        List<RetrievedChunk> rescored = new ArrayList<>();
        
        // Re-score each retrieved chunk based on word overlap similarity
        for (RetrievedChunk rc : candidates) {
            rescored.add(rc.withScore(jaccard(q, tokens(rc.chunk().text()))));
        }
        
        // Sort candidates in descending order of similarity score (highest score first)
        rescored.sort(Comparator.comparingDouble(RetrievedChunk::score).reversed());
        
        // Return top-N elements
        return rescored.subList(0, Math.min(topN, rescored.size()));
    }

    /**
     * Calculates Jaccard similarity score between two token sets.
     */
    private double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) return 0;
        Set<String> inter = new HashSet<>(a);
        inter.retainAll(b); // Intersection
        Set<String> union = new HashSet<>(a);
        union.addAll(b);    // Union
        return (double) inter.size() / union.size();
    }

    /** Tokenizes, lowercases, and strips punctuation from a string to form a set of tokens. */
    private Set<String> tokens(String s) {
        return new HashSet<>(Arrays.asList(s.toLowerCase().replaceAll("[^a-z0-9\\s]", " ").trim().split("\\s+")));
    }
}

