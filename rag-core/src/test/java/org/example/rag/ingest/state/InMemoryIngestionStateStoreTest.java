package org.example.rag.ingest.state;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/** Verifies the state ledger's find/upsert/delete/count behaviour used for incremental decisions. */
class InMemoryIngestionStateStoreTest {

    @Test
    void test_upsert_then_find() {
        InMemoryIngestionStateStore s = new InMemoryIngestionStateStore();
        s.upsert(new DocState("doc:a", "hash1", "v1", 3));
        Optional<DocState> found = s.find("doc:a");
        assertTrue(found.isPresent());
        assertEquals("hash1", found.get().contentHash());
        assertEquals(3, found.get().chunkCount());
    }

    @Test
    void test_upsert_overwritesExisting() {
        InMemoryIngestionStateStore s = new InMemoryIngestionStateStore();
        s.upsert(new DocState("doc:a", "hash1", "v1", 3));
        s.upsert(new DocState("doc:a", "hash2", "v2", 5)); // same key -> replace
        assertEquals("hash2", s.find("doc:a").orElseThrow().contentHash());
        assertEquals(1, s.count());
    }

    @Test
    void test_findMissing_returnsEmpty() {
        assertTrue(new InMemoryIngestionStateStore().find("nope").isEmpty());
    }

    @Test
    void test_delete_removesEntry() {
        InMemoryIngestionStateStore s = new InMemoryIngestionStateStore();
        s.upsert(new DocState("doc:a", "h", "v", 1));
        s.delete("doc:a");
        assertEquals(0, s.count());
    }
}
