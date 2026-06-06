package org.example.rag.ingest;

import org.example.rag.chunk.Chunker;
import org.example.rag.chunk.ChunkerFactory;
import org.example.rag.chunk.ChunkerType;
import org.example.rag.embed.EmbeddingProvider;
import org.example.rag.ingest.state.DocState;
import org.example.rag.ingest.state.IngestionStateStore;
import org.example.rag.model.Chunk;
import org.example.rag.model.IngestItem;
import org.example.rag.model.RagDocument;
import org.example.rag.model.UpsertItem;
import org.example.rag.normalize.Normalizer;
import org.example.rag.store.VectorStore;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The heart of the offline indexing path. Given a worklist (the day's new/updated documents), it
 * brings each document up to date in the search store while honouring four production requirements:
 *
 * <ol>
 *   <li><b>Bounded memory</b> — documents are processed one at a time, and each document's chunks are
 *       embedded and written in <em>small batches</em> that are then discarded. Peak memory is one
 *       document and one batch, never the whole corpus. This is the central fix over the reference
 *       implementation, which loaded everything at once.</li>
 *   <li><b>Incremental</b> — a content hash is compared against the state ledger; unchanged documents
 *       are skipped entirely (no embedding cost, no writes).</li>
 *   <li><b>Restartable</b> — a document's state is recorded only <em>after</em> its chunks are durably
 *       written, so a crash mid-run leaves finished documents marked done and a re-run resumes with
 *       only the unfinished ones. Re-running the same worklist is therefore safe and cheap.</li>
 *   <li><b>Error-isolated</b> — each document is processed independently; one bad file is recorded as
 *       a failure and the batch continues rather than aborting.</li>
 * </ol>
 *
 * <p>Updates use <b>delete-then-insert</b>: before writing an updated document's new chunks, all of
 * its old chunks are removed from the store, guaranteeing no orphan chunks survive from a version
 * that produced a different number of chunks.
 *
 * <p>Note the sparse/keyword vector is <em>not</em> built here — the store (Qdrant) computes BM25
 * itself with built-in corpus statistics, so incremental ingestion stays correct without any
 * client-side fitting. This service only supplies the dense embedding per chunk.
 */
public class IncrementalIngestionService {

    private final ParserFactory parserFactory;
    private final Normalizer normalizer;
    private final ChunkerFactory chunkerFactory;
    private final EmbeddingProvider embedder;
    private final VectorStore store;
    private final DeprecationDetector deprecationDetector;
    private final IngestionStateStore stateStore;
    private final boolean dropDeprecated;   // true = omit deprecated chunks at ingest; false = tag + filter at query
    private final int embedBatchSize;       // how many chunks to embed+upsert per batch (bounds memory)

    public IncrementalIngestionService(ParserFactory parserFactory, Normalizer normalizer,
                                       ChunkerFactory chunkerFactory, EmbeddingProvider embedder,
                                       VectorStore store, DeprecationDetector deprecationDetector,
                                       IngestionStateStore stateStore, boolean dropDeprecated,
                                       int embedBatchSize) {
        this.parserFactory = parserFactory;
        this.normalizer = normalizer;
        this.chunkerFactory = chunkerFactory;
        this.embedder = embedder;
        this.store = store;
        this.deprecationDetector = deprecationDetector;
        this.stateStore = stateStore;
        this.dropDeprecated = dropDeprecated;
        this.embedBatchSize = Math.max(1, embedBatchSize);
    }

    /** Per-document outcome, aggregated into the run report. */
    public enum Outcome { NEW, UPDATED, SKIPPED_UNCHANGED, FAILED }

    /** Summary of one ingestion run. */
    public record Report(int total, int created, int updated, int skipped, int failed,
                         List<String> failures) {}

    /**
     * Processes an entire worklist. Each item is handled independently; failures are collected, not
     * thrown, so one bad document does not abort the run.
     *
     * @param items the worklist
     * @param type  which chunking strategy to use (fixed or semantic)
     * @return a report of how many documents were created, updated, skipped, or failed
     */
    public Report ingestAll(List<IngestItem> items, ChunkerType type) {
        Chunker chunker = chunkerFactory.create(type);
        int created = 0, updated = 0, skipped = 0, failed = 0;
        List<String> failures = new ArrayList<>();

        for (IngestItem item : items) {
            try {
                Outcome outcome = ingestOne(item, chunker);
                switch (outcome) {
                    case NEW -> created++;
                    case UPDATED -> updated++;
                    case SKIPPED_UNCHANGED -> skipped++;
                    default -> { /* unreachable here */ }
                }
            } catch (Exception e) {
                // Error isolation: record and move on rather than failing the whole batch.
                failed++;
                failures.add(item.locator() + " :: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }
        return new Report(items.size(), created, updated, skipped, failed, failures);
    }

    /**
     * Brings a single document up to date. Returns the outcome (new / updated / skipped). Throws on a
     * genuine failure so {@link #ingestAll} can isolate it.
     */
    Outcome ingestOne(IngestItem item, Chunker chunker) throws Exception {
        // 1) Parse the raw source into uniform text + identity.
        RagDocument raw = parserFactory.forLocator(item.locator()).parse(item.locator());

        // 2) Normalize the text.
        String clean = normalizer.normalize(raw.text());

        // 3) Compute the change fingerprint over the CLEAN text (so formatting noise doesn't count
        //    as a change). This is the incremental decision input.
        String hash = sha256(clean);
        String docKey = raw.metadata().getOrDefault("doc_key", raw.id());
        String version = raw.metadata().get("version");

        // 4) Incremental decision: skip if we've already ingested this exact content.
        var prior = stateStore.find(docKey);
        if (prior.isPresent() && prior.get().contentHash().equals(hash)) {
            return Outcome.SKIPPED_UNCHANGED; // unchanged — no work, no cost
        }
        boolean isUpdate = prior.isPresent();

        // 5) Re-attach the cleaned text and chunk the document.
        RagDocument doc = new RagDocument(raw.id(), raw.title(), raw.source(), raw.type(), clean, raw.metadata());
        boolean docDeprecated = deprecationDetector.isDeprecated(doc.text());

        List<Chunk> chunks = new ArrayList<>();
        for (Chunk c : chunker.chunk(doc)) {
            boolean chunkDeprecated = docDeprecated || deprecationDetector.isDeprecated(c.text());
            if (chunkDeprecated && dropDeprecated) continue; // policy: omit deprecated content entirely
            chunks.add(withProvenance(c, docKey, version, chunkDeprecated, item.tenant()));
        }

        // 6) For an update, delete the old chunks FIRST so no orphans survive a chunk-count change.
        if (isUpdate) store.deleteByDocKey(docKey);

        // 7) Embed + upsert in small batches to keep memory flat regardless of document size.
        int written = 0;
        for (int start = 0; start < chunks.size(); start += embedBatchSize) {
            int end = Math.min(start + embedBatchSize, chunks.size());
            List<Chunk> batch = chunks.subList(start, end);

            List<String> texts = batch.stream().map(Chunk::text).toList();
            List<float[]> vectors = embedder.embedAll(texts); // one embedding call per batch

            List<UpsertItem> upserts = new ArrayList<>(batch.size());
            for (int i = 0; i < batch.size(); i++) upserts.add(new UpsertItem(batch.get(i), vectors.get(i)));
            store.upsert(upserts); // durable write of this batch
            written += upserts.size();
        }

        // 8) Record state ONLY after all chunks are durably written — this is what makes re-runs safe
        //    and the job restartable.
        stateStore.upsert(new DocState(docKey, hash, version, written));

        return isUpdate ? Outcome.UPDATED : Outcome.NEW;
    }

    /** Stamps document/version/tenant/deprecation provenance onto a chunk's metadata. */
    private Chunk withProvenance(Chunk c, String docKey, String version, boolean deprecated, String tenant) {
        Map<String, String> meta = new HashMap<>(c.metadata());
        meta.put("doc_key", docKey);
        if (version != null) meta.put("version", version);
        meta.put("deprecated", String.valueOf(deprecated));
        if (tenant != null) meta.put("tenant", tenant); // enables tenant/ACL filtering at query time
        return new Chunk(c.id(), c.docId(), c.title(), c.source(), c.index(), c.text(), meta);
    }

    /** SHA-256 hex of the given text — the content fingerprint used for change detection. */
    private static String sha256(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
