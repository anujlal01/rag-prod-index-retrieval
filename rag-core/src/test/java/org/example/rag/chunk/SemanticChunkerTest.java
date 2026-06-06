package org.example.rag.chunk;

import org.example.rag.model.RagDocument;
import org.example.rag.model.SourceType;
import org.example.rag.model.Chunk;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

/** Verifies sentence-aware splitting never cuts mid-sentence and handles empty input. */
class SemanticChunkerTest {

    private RagDocument doc(String text) {
        return new RagDocument("text:t", "T", "src", SourceType.TEXT, text, Map.of());
    }

    @Test
    void test_chunk_keepsWholeSentences() {
        // Each chunk should end on sentence punctuation, never mid-sentence.
        String text = "First sentence here. Second sentence follows. Third one closes it.";
        List<Chunk> chunks = new SemanticChunker(200, 40).chunk(doc(text));
        assertFalse(chunks.isEmpty());
        for (Chunk c : chunks) {
            String t = c.text().strip();
            assertTrue(t.endsWith(".") || t.endsWith("!") || t.endsWith("?"));
        }
    }

    @Test
    void test_chunk_emptyDocumentProducesNoChunks() {
        // Edge: empty text yields no chunks rather than throwing.
        assertTrue(new SemanticChunker(200, 40).chunk(doc("")).isEmpty());
    }
}
