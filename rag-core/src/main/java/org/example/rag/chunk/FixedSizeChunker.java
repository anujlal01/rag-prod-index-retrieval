package org.example.rag.chunk;

import org.example.rag.model.Chunk;
import org.example.rag.model.RagDocument;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Fixed-size sliding-window chunking strategy.
 * Slices document texts into chunks of a constant length, using words (whitespace splits)
 * to approximate tokens. Real-world systems should swap this for a BPE tokenizer (e.g. jtokkit).
 *
 * @param maxTokens   Target window size in words.
 * @param overlap     Number of words shared between consecutive windows to preserve context across boundaries.
 */
public record FixedSizeChunker(int maxTokens, int overlap) implements Chunker {

    /**
     * Validates sliding window boundaries.
     */
    public FixedSizeChunker {
        if (maxTokens <= 0) throw new IllegalArgumentException("maxTokens must be > 0");
        if (overlap < 0 || overlap >= maxTokens)
            throw new IllegalArgumentException("overlap must be in [0, maxTokens)");
    }

    /** Returns a default FixedSizeChunker instance with 220 words window and 40 words overlap. */
    public static FixedSizeChunker defaults() {
        return new FixedSizeChunker(220, 40);
    }

    @Override
    public List<Chunk> chunk(RagDocument doc) {
        // Approximate tokenization by splitting text along whitespace characters
        String[] words = doc.text().trim().split("\\s+");
        List<Chunk> chunks = new ArrayList<>();
        if (words.length == 0 || (words.length == 1 && words[0].isEmpty())) {
            return chunks;
        }
        
        // step defines how many new words we consume with each iteration
        int step = maxTokens - overlap;
        int index = 0;
        
        // Slide across words array. start increment is step size.
        for (int start = 0; start < words.length; start += step) {
            int end = Math.min(start + maxTokens, words.length);
            
            // Join the words array range back into a single whitespace-separated passage
            String text = String.join(" ", java.util.Arrays.copyOfRange(words, start, end));
            chunks.add(toChunk(doc, index++, text));
            
            // Terminate if the sliding window has reached the end of the text
            if (end == words.length) break;
        }
        return chunks;
    }

    /** Wraps passage text into a Chunk instance, copying over parent document metadata tags. */
    private Chunk toChunk(RagDocument doc, int index, String text) {
        Map<String, String> meta = new HashMap<>(doc.metadata());
        meta.put("chunker", "fixed");
        return new Chunk(Chunk.chunkId(doc.id(), index), doc.id(), doc.title(),
                doc.source(), index, text, meta);
    }
}

