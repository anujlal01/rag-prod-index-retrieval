package org.example.rag.ingest.state;

/**
 * The persisted record of a document we have already ingested. Used to decide, on the next run,
 * whether a document is unchanged (skip), changed (delete its chunks + re-ingest), or new (insert).
 *
 * @param docKey      stable logical id of the document (derived from its locator by the parser)
 * @param contentHash hash of the normalized text last ingested — the change signal
 * @param version     monotonic version stamp (e.g. source revision id or ingest epoch millis)
 * @param chunkCount  how many chunks the last successful ingest produced (useful for metrics/audits)
 */
public record DocState(String docKey, String contentHash, String version, int chunkCount) {}
