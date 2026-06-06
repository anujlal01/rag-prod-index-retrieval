package org.example.rag.ingest;

import org.example.rag.chunk.ChunkerFactory;
import org.example.rag.chunk.ChunkerType;
import org.example.rag.embed.HashingEmbeddingProvider;
import org.example.rag.ingest.state.InMemoryIngestionStateStore;
import org.example.rag.model.IngestItem;
import org.example.rag.normalize.Normalizer;
import org.example.rag.store.InMemoryVectorStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the full incremental ingestion flow end-to-end with the offline stack (text files only,
 * hashing embedder, in-memory store + state). Covers the three core behaviours: new documents are
 * indexed, unchanged documents are skipped on a second run, and changed documents are replaced.
 */
class IncrementalIngestionServiceTest {

    private IncrementalIngestionService service(InMemoryVectorStore store, InMemoryIngestionStateStore state) {
        return new IncrementalIngestionService(
                new ParserFactory(), new Normalizer(), new ChunkerFactory(),
                new HashingEmbeddingProvider(128), store, new DeprecationDetector(), state,
                /*dropDeprecated*/ false, /*embedBatchSize*/ 8);
    }

    @Test
    void test_ingest_newDocumentIsIndexed(@TempDir Path dir) throws Exception {
        Path doc = dir.resolve("rag.md");
        Files.writeString(doc, "Retrieval augmented generation combines search with a language model. "
                + "It grounds answers in retrieved context.");
        InMemoryVectorStore store = new InMemoryVectorStore();
        InMemoryIngestionStateStore state = new InMemoryIngestionStateStore();

        var report = service(store, state).ingestAll(
                List.of(IngestItem.of(doc.toString())), ChunkerType.SEMANTIC);

        assertEquals(1, report.created());
        assertEquals(0, report.failed());
        assertTrue(store.count() >= 1);
        assertEquals(1, state.count());
    }

    @Test
    void test_ingest_unchangedDocumentIsSkippedOnSecondRun(@TempDir Path dir) throws Exception {
        Path doc = dir.resolve("rag.md");
        Files.writeString(doc, "Hybrid search runs dense and keyword retrieval and fuses the results.");
        InMemoryVectorStore store = new InMemoryVectorStore();
        InMemoryIngestionStateStore state = new InMemoryIngestionStateStore();
        var svc = service(store, state);
        List<IngestItem> work = List.of(IngestItem.of(doc.toString()));

        svc.ingestAll(work, ChunkerType.SEMANTIC);            // first run: new
        long afterFirst = store.count();
        var second = svc.ingestAll(work, ChunkerType.SEMANTIC); // second run: unchanged

        assertEquals(1, second.skipped());
        assertEquals(0, second.created());
        assertEquals(afterFirst, store.count()); // nothing re-written
    }

    @Test
    void test_ingest_changedDocumentIsReplaced(@TempDir Path dir) throws Exception {
        Path doc = dir.resolve("rag.md");
        Files.writeString(doc, "Original content about reranking with a cross encoder.");
        InMemoryVectorStore store = new InMemoryVectorStore();
        InMemoryIngestionStateStore state = new InMemoryIngestionStateStore();
        var svc = service(store, state);
        List<IngestItem> work = List.of(IngestItem.of(doc.toString()));

        svc.ingestAll(work, ChunkerType.SEMANTIC);  // new
        Files.writeString(doc, "Completely different content about vector databases and HNSW indexes now.");
        var updated = svc.ingestAll(work, ChunkerType.SEMANTIC); // changed -> update

        assertEquals(1, updated.updated());
        assertEquals(0, updated.created());
        assertEquals(1, state.count()); // still one document tracked
    }
}
