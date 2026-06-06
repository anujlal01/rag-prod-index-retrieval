package org.example.rag.store;

import org.example.rag.model.Chunk;
import org.example.rag.model.RetrievedChunk;
import org.example.rag.model.UpsertItem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A network-free {@link VectorStore} used for local development, tests, and offline runs of the
 * ingestion job and eval harness. It needs no Qdrant, no credentials, and no network.
 *
 * <p>It mirrors the production store's <b>behaviour</b> so the rest of the system runs unchanged:
 * <ul>
 *   <li><b>Dense leg</b> — cosine similarity between the query vector and each stored dense vector.</li>
 *   <li><b>Sparse leg</b> — a naive keyword-overlap (Jaccard) score standing in for BM25, so that
 *       hybrid mode exercises a real second ranked list. The genuine BM25 lives in Qdrant; this
 *       stand-in exists only so the fusion path can be tested offline.</li>
 *   <li><b>Fusion</b> — Reciprocal Rank Fusion of the two ranked lists, the same algorithm Qdrant
 *       applies server-side, implemented here so offline results resemble production.</li>
 *   <li><b>Filtering</b> — exact key=value metadata match applied before scoring ("filter, then
 *       vector"); this is where tenant/ACL filtering takes effect.</li>
 * </ul>
 *
 * <p>Everything is kept in one map keyed by chunk id, so re-upserting an id overwrites it, exactly
 * like a real store. State is lost on exit — this is a test double, not a durable store.
 */
public class InMemoryVectorStore implements VectorStore {

    /** One stored record: the chunk plus its dense vector. The sparse signal is derived from text. */
    private record Entry(Chunk chunk, float[] dense) {}

    // Insertion-ordered for stable, repeatable iteration in tests.
    private final Map<String, Entry> entries = new LinkedHashMap<>();

    // RRF smoothing constant (the standard default from the original RRF paper).
    private static final int RRF_K = 60;

    @Override
    public void ensureCollection(int denseDimension) {
        // Nothing to create for an in-memory map; the dimension is accepted for interface symmetry.
    }

    @Override
    public void upsert(List<UpsertItem> items) {
        // Upsert by chunk id: a repeated id replaces the previous entry rather than duplicating it.
        for (UpsertItem it : items) entries.put(it.chunk().id(), new Entry(it.chunk(), it.dense()));
    }

    @Override
    public void deleteByDocKey(String docKey) {
        // Remove every chunk whose metadata doc_key matches — clean replacement of an updated document.
        entries.values().removeIf(e -> docKey.equals(e.chunk().metadata().get("doc_key")));
    }

    @Override
    public List<RetrievedChunk> hybridSearch(String queryText, float[] denseQuery, int topK,
                                             Map<String, String> filter) {
        // Apply the metadata filter first ("filter, then vector").
        List<Entry> candidates = new ArrayList<>();
        for (Entry e : entries.values()) if (matches(e.chunk(), filter)) candidates.add(e);
        if (candidates.isEmpty()) return List.of();

        // Dense ranked list by cosine similarity.
        List<RetrievedChunk> denseHits = rank(candidates, e -> cosine(denseQuery, e.dense()), topK * 4);

        // Sparse ranked list by keyword overlap (stand-in for BM25; real BM25 is server-side in Qdrant).
        Set<String> qTokens = tokenize(queryText);
        List<RetrievedChunk> sparseHits =
                rank(candidates, e -> jaccard(qTokens, tokenize(e.chunk().text())), topK * 4);

        // Fuse the two ranked lists with RRF, then take the top-K.
        return rrf(List.of(denseHits, sparseHits), topK);
    }

    @Override public long count() { return entries.size(); }
    @Override public void close() { /* in-memory: nothing to release */ }

    // ---- helpers ----

    private List<RetrievedChunk> rank(List<Entry> candidates,
                                      java.util.function.ToDoubleFunction<Entry> scorer, int n) {
        List<RetrievedChunk> scored = new ArrayList<>(candidates.size());
        for (Entry e : candidates) scored.add(new RetrievedChunk(e.chunk(), scorer.applyAsDouble(e)));
        scored.sort(Comparator.comparingDouble(RetrievedChunk::score).reversed());
        return scored.subList(0, Math.min(n, scored.size()));
    }

    private List<RetrievedChunk> rrf(List<List<RetrievedChunk>> lists, int topK) {
        Map<String, Double> fused = new LinkedHashMap<>();
        Map<String, RetrievedChunk> byId = new LinkedHashMap<>();
        for (List<RetrievedChunk> list : lists) {
            for (int rank = 0; rank < list.size(); rank++) {
                RetrievedChunk rc = list.get(rank);
                String id = rc.chunk().id();
                fused.merge(id, 1.0 / (RRF_K + rank + 1), Double::sum); // rank is 0-based, so +1
                byId.putIfAbsent(id, rc);
            }
        }
        List<RetrievedChunk> merged = new ArrayList<>();
        for (var e : fused.entrySet()) merged.add(byId.get(e.getKey()).withScore(e.getValue()));
        merged.sort(Comparator.comparingDouble(RetrievedChunk::score).reversed());
        return merged.subList(0, Math.min(topK, merged.size()));
    }

    private boolean matches(Chunk c, Map<String, String> filter) {
        if (filter == null || filter.isEmpty()) return true;
        for (var e : filter.entrySet()) {
            if (!e.getValue().equals(c.metadata().get(e.getKey()))) return false;
        }
        return true;
    }

    private static double cosine(float[] a, float[] b) {
        double dot = 0, na = 0, nb = 0;
        int n = Math.min(a.length, b.length);
        for (int i = 0; i < n; i++) { dot += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i]; }
        return (na == 0 || nb == 0) ? 0 : dot / (Math.sqrt(na) * Math.sqrt(nb));
    }

    private static Set<String> tokenize(String s) {
        return new HashSet<>(Arrays.asList(
                s.toLowerCase().replaceAll("[^a-z0-9\\s]", " ").trim().split("\\s+")));
    }

    private static double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) return 0;
        Set<String> inter = new HashSet<>(a); inter.retainAll(b);
        Set<String> union = new HashSet<>(a); union.addAll(b);
        return (double) inter.size() / union.size();
    }
}
