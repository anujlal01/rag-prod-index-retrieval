package org.example.rag.model;

/**
 * One entry in an ingestion worklist: a locator the upstream system says is new or updated.
 *
 * <p>The pipeline is worklist-driven (no full-corpus scan): some other system hands us the list of
 * files/URLs that changed since the last run. We still compute a content hash per item so the run is
 * idempotent — if the same locator appears twice, or a failed run is retried, an unchanged item is
 * skipped rather than re-embedded.
 *
 * @param locator   file path, Wikipedia title/URL, or other source address (drives parser selection)
 * @param tenant    optional tenant/owner id stamped into every chunk for access-control filtering; may be null
 */
public record IngestItem(String locator, String tenant) {
    public static IngestItem of(String locator) { return new IngestItem(locator, null); }
}
