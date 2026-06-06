package org.example.rag.config;

import org.example.rag.dedup.Deduplicator;
import org.example.rag.embed.EmbeddingProvider;
import org.example.rag.embed.HashingEmbeddingProvider;
import org.example.rag.embed.OpenAiEmbeddingProvider;
import org.example.rag.generate.ClaudeGenerator;
import org.example.rag.generate.Generator;
import org.example.rag.generate.TemplateGenerator;
import org.example.rag.ground.CitationBuilder;
import org.example.rag.ground.GroundedPrompt;
import org.example.rag.ingest.DeprecationDetector;
import org.example.rag.ingest.IncrementalIngestionService;
import org.example.rag.ingest.ParserFactory;
import org.example.rag.ingest.state.InMemoryIngestionStateStore;
import org.example.rag.ingest.state.IngestionStateStore;
import org.example.rag.ingest.state.PostgresIngestionStateStore;
import org.example.rag.normalize.Normalizer;
import org.example.rag.chunk.ChunkerFactory;
import org.example.rag.pipeline.QueryPipeline;
import org.example.rag.rerank.CohereReranker;
import org.example.rag.rerank.LexicalReranker;
import org.example.rag.rerank.Reranker;
import org.example.rag.retrieve.FreshnessFilter;
import org.example.rag.retrieve.HybridRetriever;
import org.example.rag.retrieve.VersionOracle;
import org.example.rag.store.InMemoryVectorStore;
import org.example.rag.store.QdrantVectorStore;
import org.example.rag.store.VectorStore;

/**
 * The composition root: turns a {@link RagConfig} into ready-to-use components, wiring the live
 * cloud stack or the network-free offline stack depending on {@code config.offline()}. Both runnables
 * (ingestion job, serving service) build what they need from here, so the assembly logic lives in one
 * place and the two runnables can never drift apart on how a component is constructed.
 *
 * <p>Live stack: OpenAI embeddings, Qdrant store, Cohere reranker, Claude generator, Postgres state.
 * <br>Offline stack: hashing embeddings, in-memory store, lexical reranker, template generator,
 * in-memory state — no credentials, no network, used for local dev, tests, and demos.
 *
 * <p><b>Resource note:</b> the {@link VectorStore} and (for Postgres) the {@link IngestionStateStore}
 * hold connections; callers should {@code close()} the store when done. The serving service keeps
 * them open for its lifetime; the batch job closes them on exit.
 */
public final class RagComponents {

    private final RagConfig cfg;

    // Built once and reused. The store is shared so its connection pool is not duplicated.
    private final EmbeddingProvider embedder;
    private final VectorStore store;
    private final IngestionStateStore stateStore;

    public RagComponents(RagConfig cfg) {
        this.cfg = cfg;
        this.embedder = buildEmbedder();
        this.store = buildStore();
        this.stateStore = buildStateStore();
        // Make sure the collection/schema exists before anyone reads or writes.
        this.store.ensureCollection(cfg.embedDim());
    }

    // ---- shared singletons ----
    public RagConfig config() { return cfg; }
    public EmbeddingProvider embedder() { return embedder; }
    public VectorStore store() { return store; }
    public IngestionStateStore stateStore() { return stateStore; }

    /** Releases store (and any pooled) resources. */
    public void close() { store.close(); }

    // ---- assemblers ----

    /** The offline-aware dense embedder. */
    private EmbeddingProvider buildEmbedder() {
        if (cfg.offline()) return new HashingEmbeddingProvider(cfg.embedDim());
        return new OpenAiEmbeddingProvider(cfg.openAiApiKey(), cfg.embedModel(), cfg.embedDim());
    }

    /** The offline-aware vector store. */
    private VectorStore buildStore() {
        if (cfg.offline()) return new InMemoryVectorStore();
        return new QdrantVectorStore(cfg.qdrantHost(), cfg.qdrantPort(), cfg.qdrantTls(),
                cfg.qdrantApiKey(), cfg.qdrantCollection());
    }

    /** The offline-aware state ledger. */
    private IngestionStateStore buildStateStore() {
        if (cfg.offline() || cfg.jdbcUrl().isBlank()) return new InMemoryIngestionStateStore();
        return new PostgresIngestionStateStore(DataSources.hikari(cfg.jdbcUrl(), cfg.jdbcUser(), cfg.jdbcPassword()));
    }

    /** Builds the ingestion service (used by the batch job). */
    public IncrementalIngestionService ingestionService() {
        return new IncrementalIngestionService(
                new ParserFactory(), new Normalizer(), new ChunkerFactory(),
                embedder, store, new DeprecationDetector(), stateStore,
                cfg.dropDeprecated(), cfg.embedBatchSize());
    }

    /** Builds the read-side query pipeline (used by the serving service and the eval harness). */
    public QueryPipeline queryPipeline() {
        HybridRetriever.Mode mode = (cfg.retrievalMode() == RagConfig.Mode.HYBRID)
                ? HybridRetriever.Mode.HYBRID : HybridRetriever.Mode.DENSE;
        HybridRetriever retriever = new HybridRetriever(embedder, store, mode);

        // Freshness needs "latest version per doc". The serving side reads it from the state ledger;
        // offline uses a permissive oracle. (A read-only Postgres oracle can be supplied in live mode.)
        VersionOracle oracle = VersionOracle.alwaysLatest();

        FreshnessFilter freshness = new FreshnessFilter(oracle);
        Reranker reranker = cfg.offline() ? new LexicalReranker()
                : new CohereReranker(cfg.cohereApiKey(), cfg.cohereModel());
        Generator generator = cfg.offline() ? new TemplateGenerator()
                : new ClaudeGenerator(cfg.anthropicApiKey(), cfg.claudeModel());

        return new QueryPipeline(retriever, freshness, reranker,
                new Deduplicator(cfg.dedupThreshold()), new CitationBuilder(), new GroundedPrompt(),
                generator, cfg.candidateK(), cfg.finalN());
    }
}
