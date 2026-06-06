package org.example.rag.embed;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;

import java.util.ArrayList;
import java.util.List;

/**
 * Dense embeddings via OpenAI's REST API.
 * Uses the LangChain4j integration to query the {@code text-embedding-3-large} model.
 *
 * <p>Requires the {@code OPENAI_API_KEY} environment variable.
 * Configured to support dimension shortening (e.g. shortening the native 3072 dimension vectors
 * down to 1024) to reduce index footprint while preserving search accuracy.
 */
public class OpenAiEmbeddingProvider implements EmbeddingProvider {

    private final OpenAiEmbeddingModel model;
    private final int dimension;

    public OpenAiEmbeddingProvider(String apiKey, String modelName, int dimension) {
        this.dimension = dimension;
        // Wires LangChain4j OpenAI client
        this.model = OpenAiEmbeddingModel.builder()
                .apiKey(apiKey)
                .modelName(modelName)        // e.g. "text-embedding-3-large"
                // Configures target output dimension. text-embedding-3 models natively support
                // shortening via principal components analysis alignment.
                .dimensions(dimension)
                .build();
    }

    @Override
    public float[] embed(String text) {
        // Invokes OpenAI embedding generation endpoint for a single string
        return model.embed(text).content().vector();
    }

    @Override
    public List<float[]> embedAll(List<String> texts) {
        // Wrap raw strings in TextSegment items expected by LangChain4j
        List<TextSegment> segments = texts.stream().map(TextSegment::from).toList();
        
        // Execute batch API call to request embeddings
        List<Embedding> embeddings = model.embedAll(segments).content();
        
        // Extract floats and return
        List<float[]> out = new ArrayList<>(embeddings.size());
        for (Embedding e : embeddings) out.add(e.vector());
        return out;
    }

    @Override public int dimension() { return dimension; }
    @Override public String name() { return "openai"; }
}

