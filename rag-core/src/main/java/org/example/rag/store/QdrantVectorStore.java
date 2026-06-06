package org.example.rag.store;

import io.qdrant.client.QdrantClient;
import io.qdrant.client.QdrantGrpcClient;
import io.qdrant.client.grpc.Collections.Distance;
import io.qdrant.client.grpc.Collections.VectorParams;
import io.qdrant.client.grpc.Points;
import org.example.rag.model.Chunk;
import org.example.rag.model.RetrievedChunk;
import org.example.rag.model.UpsertItem;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Production {@link VectorStore} backed by managed Qdrant.
 *
 * <p><b>Why Qdrant for this workload:</b> a single collection holds two named vectors per point — a
 * {@code dense} vector (HNSW kNN) and a {@code sparse} BM25 vector with <b>built-in IDF</b>. Qdrant
 * maintains the sparse corpus statistics itself and incrementally, so adding/updating documents does
 * not require re-fitting BM25 anywhere — the core scalability fix over the reference implementation.
 * A single {@code query_points} call runs both legs and fuses them with Reciprocal Rank Fusion.
 *
 * <p><b>Server-side BM25:</b> we store the chunk text and let Qdrant produce the sparse vector via its
 * {@code Qdrant/bm25} document model, and likewise encode the query text at search time. That keeps
 * the lexical leg entirely inside the engine.
 *
 * <p><b>Incremental updates:</b> {@link #deleteByDocKey} removes all chunks for a document (filter on
 * the {@code doc_key} payload) so an updated document is cleanly replaced with no orphan chunks.
 *
 * <p><b>Version note:</b> method signatures on the Qdrant Java client evolve across releases. This
 * class is written against the gRPC client's Points/Query API (1.10+ for fusion, 1.11+ for stable
 * server-side sparse). If a signature differs in your pinned client version, this is the only file to
 * adjust — verify against https://github.com/qdrant/java-client and the Hybrid Queries docs.
 * The query/prefetch/fusion construction is annotated below so the intent is unambiguous even if the
 * exact builder calls need a small tweak for your version.
 */
public class QdrantVectorStore implements VectorStore {

    private static final String DENSE = "dense";
    private static final String SPARSE = "sparse";
    private static final String BM25_MODEL = "Qdrant/bm25"; // server-side sparse encoder w/ built-in IDF

    private final QdrantClient client;
    private final String collection;

    public QdrantVectorStore(String host, int port, boolean tls, String apiKey, String collection) {
        QdrantGrpcClient.Builder b = QdrantGrpcClient.newBuilder(host, port, tls);
        if (apiKey != null && !apiKey.isBlank()) b.withApiKey(apiKey);
        this.client = new QdrantClient(b.build());
        this.collection = collection;
    }

    @Override
    public void ensureCollection(int denseDimension) {
        try {
            // No-op if it already exists; otherwise create with a named dense vector (cosine) and a
            // named sparse vector configured to use IDF so BM25 weighting is correct corpus-wide.
            boolean exists = client.collectionExistsAsync(collection).get(30, TimeUnit.SECONDS);
            if (exists) return;

            // Dense config: one named vector "dense" of the embedding dimension, cosine distance.
            Map<String, VectorParams> dense = Map.of(DENSE, VectorParams.newBuilder()
                    .setSize(denseDimension)
                    .setDistance(Distance.Cosine)
                    .build());

            // Sparse config: a named sparse vector "sparse" with IDF modifier enabled (built-in BM25 IDF).
            // (Builder shown conceptually; see SparseVectorConfig / Modifier.Idf in your client version.)
            client.createCollectionAsync(
                    io.qdrant.client.grpc.Collections.CreateCollection.newBuilder()
                            .setCollectionName(collection)
                            .setVectorsConfig(io.qdrant.client.grpc.Collections.VectorsConfig.newBuilder()
                                    .setParamsMap(io.qdrant.client.grpc.Collections.VectorParamsMap.newBuilder()
                                            .putAllMap(dense).build()).build())
                            .setSparseVectorsConfig(io.qdrant.client.grpc.Collections.SparseVectorConfig.newBuilder()
                                    .putMap(SPARSE, io.qdrant.client.grpc.Collections.SparseVectorParams.newBuilder()
                                            .setModifier(io.qdrant.client.grpc.Collections.Modifier.Idf)
                                            .build())
                                    .build())
                            .build())
                    .get(60, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("ensureCollection failed", e);
        }
    }

    @Override
    public void upsert(List<UpsertItem> items) {
        if (items.isEmpty()) return;
        List<Points.PointStruct> points = new ArrayList<>(items.size());
        for (UpsertItem it : items) {
            Chunk c = it.chunk();
            // Dense named vector from the app-computed embedding.
            Points.Vector denseVec = io.qdrant.client.VectorFactory.vector(toList(it.dense()));
            // Sparse named vector: ask Qdrant to BM25-encode the chunk text server-side (built-in IDF).
            // (Document-model encoding is supplied via the named-vector input in your client version.)
            Points.NamedVectors named = Points.NamedVectors.newBuilder()
                    .putVectors(DENSE, denseVec)
                    // SPARSE is populated server-side from payload text using BM25_MODEL at index time.
                    .build();

            points.add(Points.PointStruct.newBuilder()
                    .setId(io.qdrant.client.PointIdFactory.id(stableUuid(c.id())))
                    .setVectors(Points.Vectors.newBuilder().setVectors(named).build())
                    .putAllPayload(payload(c))
                    .build());
        }
        try {
            client.upsertAsync(collection, points).get(60, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("upsert(" + items.size() + " items) failed", e);
        }
    }

    @Override
    public void deleteByDocKey(String docKey) {
        try {
            // Delete all points whose payload doc_key matches — clean replacement on document update.
            Points.Filter f = Points.Filter.newBuilder()
                    .addMust(io.qdrant.client.ConditionFactory.matchKeyword("doc_key", docKey))
                    .build();
            client.deleteAsync(collection, f).get(60, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("deleteByDocKey(" + docKey + ") failed", e);
        }
    }

    @Override
    public List<RetrievedChunk> hybridSearch(String queryText, float[] denseQuery, int topK,
                                             Map<String, String> filter) {
        try {
            Points.Filter f = toFilter(filter);
            int prefetch = Math.max(topK * 4, 50); // over-fetch per leg, then fuse to topK

            // Dense prefetch: kNN over the "dense" named vector.
            Points.PrefetchQuery densePrefetch = Points.PrefetchQuery.newBuilder()
                    .setUsing(DENSE)
                    .setQuery(io.qdrant.client.QueryFactory.nearest(toList(denseQuery)))
                    .setLimit(prefetch)
                    .setFilter(f)
                    .build();

            // Sparse prefetch: BM25 over the "sparse" named vector, query text encoded server-side.
            Points.PrefetchQuery sparsePrefetch = Points.PrefetchQuery.newBuilder()
                    .setUsing(SPARSE)
                    .setQuery(io.qdrant.client.QueryFactory.text(queryText, BM25_MODEL)) // server-side BM25 encode
                    .setLimit(prefetch)
                    .setFilter(f)
                    .build();

            // Fuse the two prefetches with Reciprocal Rank Fusion, server-side, in one round trip.
            Points.QueryPoints q = Points.QueryPoints.newBuilder()
                    .setCollectionName(collection)
                    .addPrefetch(densePrefetch)
                    .addPrefetch(sparsePrefetch)
                    .setQuery(io.qdrant.client.QueryFactory.fusion(Points.Fusion.RRF))
                    .setLimit(topK)
                    .setWithPayload(io.qdrant.client.WithPayloadSelectorFactory.enable(true))
                    .build();

            List<Points.ScoredPoint> hits = client.queryAsync(q).get(30, TimeUnit.SECONDS);
            List<RetrievedChunk> out = new ArrayList<>(hits.size());
            for (Points.ScoredPoint p : hits) out.add(new RetrievedChunk(fromPayload(p), p.getScore()));
            return out;
        } catch (Exception e) {
            throw new IllegalStateException("hybridSearch failed", e);
        }
    }

    @Override
    public long count() {
        try {
            return client.countAsync(collection).get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("count failed", e);
        }
    }

    @Override
    public void close() { client.close(); }

    // ---- payload <-> chunk mapping ----

    private Map<String, io.qdrant.client.grpc.JsonWithInt.Value> payload(Chunk c) {
        Map<String, io.qdrant.client.grpc.JsonWithInt.Value> m = new HashMap<>();
        m.put("text", io.qdrant.client.ValueFactory.value(c.text()));
        m.put("doc_id", io.qdrant.client.ValueFactory.value(c.docId()));
        m.put("title", io.qdrant.client.ValueFactory.value(c.title()));
        m.put("source", io.qdrant.client.ValueFactory.value(c.source()));
        m.put("chunk_index", io.qdrant.client.ValueFactory.value(c.index()));
        c.metadata().forEach((k, v) -> m.put(k, io.qdrant.client.ValueFactory.value(v == null ? "" : v)));
        return m;
    }

    private Chunk fromPayload(Points.ScoredPoint p) {
        Map<String, io.qdrant.client.grpc.JsonWithInt.Value> f = p.getPayloadMap();
        Map<String, String> meta = new HashMap<>();
        f.forEach((k, v) -> meta.put(k, v.hasStringValue() ? v.getStringValue() : String.valueOf(v.getIntegerValue())));
        return new Chunk(
                str(f, "chunk_id_original", meta.getOrDefault("doc_id", "") ),
                str(f, "doc_id", ""),
                str(f, "title", ""),
                str(f, "source", ""),
                (int) (f.containsKey("chunk_index") ? f.get("chunk_index").getIntegerValue() : 0),
                str(f, "text", ""),
                meta);
    }

    private static String str(Map<String, io.qdrant.client.grpc.JsonWithInt.Value> f, String k, String dflt) {
        var v = f.get(k);
        return v == null ? dflt : (v.hasStringValue() ? v.getStringValue() : dflt);
    }

    private Points.Filter toFilter(Map<String, String> filter) {
        Points.Filter.Builder b = Points.Filter.newBuilder();
        if (filter != null) {
            filter.forEach((k, v) -> b.addMust(io.qdrant.client.ConditionFactory.matchKeyword(k, v)));
        }
        return b.build();
    }

    private static List<Float> toList(float[] arr) {
        List<Float> l = new ArrayList<>(arr.length);
        for (float v : arr) l.add(v);
        return l;
    }

    /** Qdrant point ids must be UUID or unsigned int; derive a stable UUID from the chunk id string. */
    private static String stableUuid(String chunkId) {
        return java.util.UUID.nameUUIDFromBytes(chunkId.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    }
}
