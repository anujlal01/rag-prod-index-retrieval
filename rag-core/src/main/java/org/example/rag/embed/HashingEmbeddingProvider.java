package org.example.rag.embed;

import java.util.ArrayList;
import java.util.List;

/**
 * A deterministic, network-free dense embedder used for --offline mode and tests.
 *
 * <p><b>Algorithm:</b>
 * It tokenizes text on non-word boundaries, lowercases each word, hashes the string using Java's {@code hashCode()},
 * maps it into a fixed-dimension vector bucket using modulo arithmetic, accumulates occurrences to form a bag-of-words
 * vector, and finally performs L2-normalization to ensure unit length.
 *
 * <p>While not semantically aware, this approach is deterministic and provides the mathematical properties of a dense
 * vector space (unit sphere cosine similarity). This enables local integration testing of the entire vector indexing
 * and search retrieval pipeline without calling cloud API endpoints.
 */
public class HashingEmbeddingProvider implements EmbeddingProvider {

    private final int dimension;

    public HashingEmbeddingProvider() { this(256); }
    public HashingEmbeddingProvider(int dimension) { this.dimension = dimension; }

    @Override
    public float[] embed(String text) {
        float[] v = new float[dimension];
        
        // Tokenize text input by splitting on non-word characters (spaces, punctuation, symbols)
        for (String token : text.toLowerCase().split("\\W+")) {
            if (token.isEmpty()) continue;
            
            // Map the token's hash code into the vector dimensions using non-negative modulo
            int idx = Math.floorMod(token.hashCode(), dimension);
            // Increment the value at that dimension (bag of words)
            v[idx] += 1.0f;
        }
        
        // Calculate L2-norm (Euclidean length) of the vector
        double norm = 0;
        for (float x : v) norm += x * x;
        norm = Math.sqrt(norm);
        
        // If norm is positive, scale vector components down to achieve unit length (L2 normalization)
        if (norm > 0) {
            for (int i = 0; i < v.length; i++) {
                v[i] /= (float) norm;
            }
        }
        return v;
    }

    @Override
    public List<float[]> embedAll(List<String> texts) {
        List<float[]> out = new ArrayList<>(texts.size());
        for (String t : texts) out.add(embed(t));
        return out;
    }

    @Override public int dimension() { return dimension; }
    @Override public String name() { return "hashing-offline"; }
}

