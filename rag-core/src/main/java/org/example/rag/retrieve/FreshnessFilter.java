package org.example.rag.retrieve;

import org.example.rag.model.RetrievedChunk;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A query-time safety guard that removes chunks which should not influence the answer:
 * <ol>
 *   <li><b>Deprecated</b> chunks — those carrying metadata {@code deprecated=true} (content that
 *       announced its own obsolescence at ingest time).</li>
 *   <li><b>Stale</b> chunks — those whose stamped {@code version} is older than the latest known
 *       version of their document, per the {@link VersionOracle}. This catches leftovers from a
 *       previous version of a document.</li>
 * </ol>
 *
 * <p>This runs after retrieval and before reranking, so stale or retired material is dropped even
 * if it scored well in search.
 */
public class FreshnessFilter {

    private final VersionOracle versions;

    public FreshnessFilter(VersionOracle versions) {
        this.versions = versions;
    }

    /** Returns only the chunks that are active and on the latest version of their document. */
    public List<RetrievedChunk> filter(List<RetrievedChunk> chunks) {
        List<RetrievedChunk> kept = new ArrayList<>();
        for (RetrievedChunk rc : chunks) {
            Map<String, String> md = rc.chunk().metadata();

            // 1) Drop anything explicitly flagged deprecated.
            if ("true".equalsIgnoreCase(md.getOrDefault("deprecated", "false"))) continue;

            // 2) Drop anything from a superseded version of its document.
            String docKey = md.getOrDefault("doc_key", rc.chunk().docId());
            String version = md.get("version");
            if (!versions.isLatest(docKey, version)) continue;

            kept.add(rc);
        }
        return kept;
    }
}
