package org.example.rag.ingest.state;

import java.util.Optional;

/**
 * Persisted ledger of "what we have already ingested," keyed by document. This is what makes
 * ingestion <b>incremental</b> (skip unchanged docs) and <b>restartable</b> (a doc is only recorded
 * after its chunks are durably upserted, so a crash mid-run re-processes only the unfinished docs).
 *
 * <p>Production implementation is {@link PostgresIngestionStateStore} (transactional, queryable).
 * {@link InMemoryIngestionStateStore} exists for tests and local dev so the project runs with no DB.
 *
 * <p>Contract: {@link #upsert} must be called <em>after</em> the document's chunks are successfully
 * written to the vector store, never before — otherwise a crash between recording state and writing
 * chunks would leave a document marked "done" with no chunks indexed.
 */
public interface IngestionStateStore {

    /** Returns the last recorded state for a document, or empty if we've never ingested it. */
    Optional<DocState> find(String docKey);

    /** Records (inserts or updates) the state for a document after its chunks are durably written. */
    void upsert(DocState state);

    /** Removes a document's state entirely (used when a document is deleted from the corpus). */
    void delete(String docKey);

    /** Total documents currently tracked. */
    long count();
}
