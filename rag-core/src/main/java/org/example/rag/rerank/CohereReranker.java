package org.example.rag.rerank;

import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.cohere.CohereScoringModel;
import dev.langchain4j.model.scoring.ScoringModel;
import org.example.rag.model.RetrievedChunk;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Cross-encoder reranking via Cohere's Scoring API.
 * Uses the LangChain4j integration to query the {@code rerank-v3.5} model.
 *
 * <p><b>How it works:</b>
 * Unlike a bi-encoder (which encodes query and documents separately), a cross-encoder processes
 * the query and candidate documents simultaneously through self-attention layers. This produces
 * significantly more accurate relevance/re-scoring values than bi-encoder retrieval.
 *
 * <p>Requires the {@code COHERE_API_KEY} environment variable.
 */
public class CohereReranker implements Reranker {

    private final ScoringModel model;

    public CohereReranker(String apiKey, String modelName) {
        // Wire Cohere scoring client using LangChain4j
        this.model = CohereScoringModel.builder()
                .apiKey(apiKey)
                .modelName(modelName)   // e.g. "rerank-v3.5"
                .build();
    }

    @Override
    public List<RetrievedChunk> rerank(String query, List<RetrievedChunk> candidates, int topN) {
        if (candidates.isEmpty()) return candidates;
        
        // Convert candidates into LangChain4j TextSegment elements
        List<TextSegment> segments = candidates.stream()
                .map(rc -> TextSegment.from(rc.chunk().text()))
                .toList();
                
        // Call Cohere API to get similarity scores for all candidate chunks in one request
        List<Double> scores = model.scoreAll(segments, query).content();

        // Map the new scores back to the original candidates list
        List<RetrievedChunk> rescored = new ArrayList<>(candidates.size());
        for (int i = 0; i < candidates.size(); i++) {
            rescored.add(candidates.get(i).withScore(scores.get(i)));
        }
        
        // Sort in descending order by score (highest relevance first)
        rescored.sort(Comparator.comparingDouble(RetrievedChunk::score).reversed());
        
        // Return the top-N results
        return rescored.subList(0, Math.min(topN, rescored.size()));
    }
}

