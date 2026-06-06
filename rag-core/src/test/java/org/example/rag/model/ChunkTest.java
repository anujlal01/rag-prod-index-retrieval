package org.example.rag.model;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Verifies the deterministic chunk-id format that makes re-ingestion overwrite rather than duplicate. */
class ChunkTest {

    @Test
    void test_chunkId_format() {
        // Happy path: id is "{docId}#{index}".
        assertEquals("wiki:RAG#3", Chunk.chunkId("wiki:RAG", 3));
    }

    @Test
    void test_chunkId_zeroIndex() {
        // Edge: first chunk uses index 0.
        assertEquals("text:notes#0", Chunk.chunkId("text:notes", 0));
    }

    @Test
    void test_chunkId_isDeterministic() {
        // Same inputs always yield the same id (this is what enables overwrite-on-reingest).
        assertEquals(Chunk.chunkId("d", 7), Chunk.chunkId("d", 7));
    }
}
