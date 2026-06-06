package org.example.rag.retrieve;

import org.example.rag.model.Chunk;
import org.example.rag.model.RetrievedChunk;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies removal of deprecated chunks and chunks from a superseded version. */
class FreshnessFilterTest {

    private RetrievedChunk rc(String id, Map<String, String> meta) {
        return new RetrievedChunk(new Chunk(id, "d", "T", "s", 0, "text", meta), 1.0);
    }

    @Test
    void test_filter_dropsDeprecated() {
        FreshnessFilter f = new FreshnessFilter(VersionOracle.alwaysLatest());
        List<RetrievedChunk> out = f.filter(List.of(
                rc("ok", Map.of("doc_key", "d", "deprecated", "false")),
                rc("dep", Map.of("doc_key", "d", "deprecated", "true"))));
        assertEquals(1, out.size());
        assertEquals("ok", out.get(0).chunk().id());
    }

    @Test
    void test_filter_dropsStaleVersion() {
        // Oracle says only version "2" is current for doc d.
        VersionOracle oracle = (docKey, version) -> "2".equals(version);
        FreshnessFilter f = new FreshnessFilter(oracle);
        List<RetrievedChunk> out = f.filter(List.of(
                rc("new", Map.of("doc_key", "d", "version", "2")),
                rc("old", Map.of("doc_key", "d", "version", "1"))));
        assertEquals(1, out.size());
        assertEquals("new", out.get(0).chunk().id());
    }

    @Test
    void test_filter_keepsFreshActiveChunks() {
        FreshnessFilter f = new FreshnessFilter(VersionOracle.alwaysLatest());
        List<RetrievedChunk> in = List.of(rc("a", Map.of("doc_key", "d", "version", "1")));
        assertEquals(1, f.filter(in).size());
    }
}
