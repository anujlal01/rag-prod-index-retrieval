package org.example.rag.chunk;

import org.example.rag.model.Chunk;
import org.example.rag.model.RagDocument;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Semantic chunking strategy that respects structural meaning boundaries.
 * Splits document content into paragraphs first, then segments each paragraph into sentences.
 * Packs whole sentences sequentially into a chunk until reaching a soft target size limit,
 * ensuring no chunk splits mid-sentence.
 *
 * @param targetTokens Soft limit size target of a single chunk (measured in words).
 * @param minTokens    Minimum token limit. If the last chunk is smaller than this, it is merged back into the previous chunk to avoid orphaned phrases.
 */
public record SemanticChunker(int targetTokens, int minTokens) implements Chunker {

    // Regex matching empty lines or spacing indicating paragraph boundaries
    private static final Pattern PARAGRAPH = Pattern.compile("\\n\\s*\\n");
    
    // Split sentences by looking for punctuation (. ! ?) followed by whitespace and a capital letter, quote, or digit.
    // Utilizes regex lookbehind (?<=...) and lookahead (?=...) to avoid swallowing the punctuation or capital letter.
    private static final Pattern SENTENCE  = Pattern.compile("(?<=[.!?])\\s+(?=[A-Z0-9\"'])");

    /** Returns a default SemanticChunker instance with 200 target tokens and 40 min tokens limit. */
    public static SemanticChunker defaults() {
        return new SemanticChunker(200, 40);
    }

    @Override
    public List<Chunk> chunk(RagDocument doc) {
        List<String> chunkTexts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int currentWords = 0;

        // Step 1: Split document text into paragraphs
        for (String paragraph : PARAGRAPH.split(doc.text().trim())) {
            if (paragraph.isBlank()) continue;
            
            // Step 2: Split paragraph into sentences
            for (String sentence : SENTENCE.split(paragraph.trim())) {
                String s = sentence.trim();
                if (s.isEmpty()) continue;
                int words = countWords(s);
                
                // If adding the sentence exceeds target size, seal current chunk and reset accumulator
                if (currentWords > 0 && currentWords + words > targetTokens) {
                    chunkTexts.add(current.toString().trim());
                    current.setLength(0);
                    currentWords = 0;
                }
                current.append(s).append(' ');
                currentWords += words;
            }
            
            // Step 3: Paragraph boundary is a natural break. If we have met target limits, seal chunk.
            if (currentWords >= targetTokens) {
                chunkTexts.add(current.toString().trim());
                current.setLength(0);
                currentWords = 0;
            }
        }
        
        // Add any remaining accumulated text as the final chunk
        if (currentWords > 0) {
            chunkTexts.add(current.toString().trim());
        }
        
        // Step 4: Merge tiny trailing chunks backward to avoid tiny fragmented contexts
        mergeTinyTail(chunkTexts);
        
        // Convert plain strings to structured Chunk instances
        return toChunks(doc, chunkTexts);
    }

    /**
     * Inspects the final index in the list. If it contains fewer than {@code minTokens},
     * its content is merged into the second-to-last chunk, and the last index is dropped.
     */
    private void mergeTinyTail(List<String> texts) {
        if (texts.size() >= 2) {
            int last = texts.size() - 1;
            if (countWords(texts.get(last)) < minTokens) {
                String merged = texts.get(last - 1) + " " + texts.get(last);
                texts.set(last - 1, merged);
                texts.remove(last);
            }
        }
    }

    /** Creates Chunk instances, tracking relative offsets (index) and tagging metadata. */
    private List<Chunk> toChunks(RagDocument doc, List<String> texts) {
        List<Chunk> chunks = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            Map<String, String> meta = new HashMap<>(doc.metadata());
            meta.put("chunker", "semantic");
            chunks.add(new Chunk(Chunk.chunkId(doc.id(), i), doc.id(), doc.title(),
                    doc.source(), i, texts.get(i), meta));
        }
        return chunks;
    }

    /** Utility to count whitespace-separated words in a string. */
    private int countWords(String s) {
        if (s.isBlank()) return 0;
        return s.trim().split("\\s+").length;
    }
}

