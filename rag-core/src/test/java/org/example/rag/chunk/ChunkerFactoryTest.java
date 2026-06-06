package org.example.rag.chunk;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Verifies the factory maps each ChunkerType to the right implementation. */
class ChunkerFactoryTest {

    private final ChunkerFactory factory = new ChunkerFactory();

    @Test
    void test_create_fixed() {
        assertTrue(factory.create(ChunkerType.FIXED) instanceof FixedSizeChunker);
    }

    @Test
    void test_create_semantic() {
        assertTrue(factory.create(ChunkerType.SEMANTIC) instanceof SemanticChunker);
    }
}
