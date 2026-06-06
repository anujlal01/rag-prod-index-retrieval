package org.example.rag.chunk;

import org.example.rag.model.RagDocument;
import org.example.rag.model.SourceType;
import org.example.rag.model.Chunk;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

/** Verifies fixed-size windowing: multiple chunks for long text, overlap, and short-text edge case. */
class FixedSizeChunkerTest {

    private RagDocument doc(String text) {
        return new RagDocument("text:t", "T", "src", SourceType.TEXT, text, Map.of());
    }

    private static String words(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append("w").append(i).append(
