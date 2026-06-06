package org.example.rag.retrieve;

/**
 * Answers, at query time, whether a retrieved chunk belongs to the latest known version of its
 * document. This is what lets the {@link FreshnessFilter} drop chunks left behind by an older
 * version (for example, when an updated document produced fewer chunks and some old ones lingered,
 * or when version pruning at ingest has not yet caught up).
 *
 * <p>It is deliberately a tiny interface so the read-only serving side can implement it by reading
 * the PostgreSQL state ledger (the same ledger the ingestion job writes), without depending on the
 * full ingestion machinery. Offline/tests can supply a trivial "everything is latest" implementation.
 */
public interface VersionOracle {

    /**
     * @param docKey  the document's stable logical id
     * @param version the version stamped on the retrieved chunk
     * @return true if this version is the latest known for the document (or if we simply don't know,
     *         in which case we keep the chunk rather than risk over-filtering)
     */
    boolean isLatest(String docKey, String version);

    /** A permissive oracle that treats every chunk as current — used offline and in tests. */
    static VersionOracle alwaysLatest() {
        return (docKey, version) -> true;
    }
}
