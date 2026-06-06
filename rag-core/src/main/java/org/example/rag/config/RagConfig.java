package org.example.rag.config;

/**
 * The single, shared, typed configuration for the whole system. Both runnables — the ingestion job
 * and the serving service — load this so there is exactly one source of truth and the same setting
 * names everywhere. Values come from environment variables (with sensible defaults), which is the
 * twelve-factor-friendly way to configure a service across dev/test/prod without code changes.
 *
 * <p>Grouped by concern. Anything secret (API keys, DB password) has no default and must be supplied.
 */
public record RagConfig(
        // ---- retrieval behaviour ----
        Mode retrievalMode,   // DENSE or HYBRID (RAG_RETRIEVAL_MODE)
        int candidateK,       // chunks retrieval returns before reranking (RAG_CANDIDATE_K)
        int finalN,           // chunks kept after reranking, placed in the prompt (RAG_FINAL_N)
        double dedupThreshold,// Jaccard cutoff for dropping near-duplicate chunks (RAG_DEDUP_THRESHOLD)

        // ---- ingestion behaviour ----
        int embedBatchSize,   // chunks embedded+upserted per batch; bounds memory (RAG_EMBED_BATCH_SIZE)
        boolean dropDeprecated,// true = omit deprecated chunks at ingest (RAG_DROP_DEPRECATED)

        // ---- embeddings (dense) ----
        boolean offline,      // true = use the network-free stack (hashing embedder, in-memory store, ...) (RAG_OFFLINE)
        String openAiApiKey,  // OPENAI_API_KEY
        String embedModel,    // OPENAI_EMBED_MODEL (default text-embedding-3-large)
        int embedDim,         // RAG_EMBED_DIM (default 1024)

        // ---- vector store (Qdrant) ----
        String qdrantHost,    // QDRANT_HOST
        int qdrantPort,       // QDRANT_PORT (default 6334, gRPC)
        boolean qdrantTls,    // QDRANT_TLS
        String qdrantApiKey,  // QDRANT_API_KEY
        String qdrantCollection, // QDRANT_COLLECTION (default rag_chunks)

        // ---- reranker (Cohere) ----
        String cohereApiKey,  // COHERE_API_KEY
        String cohereModel,   // COHERE_MODEL (default rerank-v3.5)

        // ---- generator (Anthropic) ----
        String anthropicApiKey, // ANTHROPIC_API_KEY
        String claudeModel,     // CLAUDE_MODEL (default claude-sonnet-4-5)

        // ---- state ledger (Postgres) ----
        String jdbcUrl,       // POSTGRES_URL (e.g. jdbc:postgresql://host:5432/rag)
        String jdbcUser,      // POSTGRES_USER
        String jdbcPassword   // POSTGRES_PASSWORD
) {

    /** Retrieval strategy selector. */
    public enum Mode { DENSE, HYBRID }

    /**
     * Builds a config from environment variables, applying defaults for everything non-secret.
     * Secrets are only required when {@code RAG_OFFLINE} is false (the live stack); offline mode runs
     * with none of them.
     */
    public static RagConfig fromEnv() {
        boolean offline = bool("RAG_OFFLINE", false);
        return new RagConfig(
                Mode.valueOf(env("RAG_RETRIEVAL_MODE", "HYBRID").toUpperCase()),
                intEnv("RAG_CANDIDATE_K", 50),
                intEnv("RAG_FINAL_N", 5),
                doubleEnv("RAG_DEDUP_THRESHOLD", 0.85),

                intEnv("RAG_EMBED_BATCH_SIZE", 64),
                bool("RAG_DROP_DEPRECATED", false),

                offline,
                env("OPENAI_API_KEY", ""),
                env("OPENAI_EMBED_MODEL", "text-embedding-3-large"),
                intEnv("RAG_EMBED_DIM", 1024),

                env("QDRANT_HOST", "localhost"),
                intEnv("QDRANT_PORT", 6334),
                bool("QDRANT_TLS", false),
                env("QDRANT_API_KEY", ""),
                env("QDRANT_COLLECTION", "rag_chunks"),

                env("COHERE_API_KEY", ""),
                env("COHERE_MODEL", "rerank-v3.5"),

                env("ANTHROPIC_API_KEY", ""),
                env("CLAUDE_MODEL", "claude-sonnet-4-5"),

                env("POSTGRES_URL", ""),
                env("POSTGRES_USER", ""),
                env("POSTGRES_PASSWORD", "")
        );
    }

    // ---- small env helpers ----
    private static String env(String k, String dflt) {
        String v = System.getenv(k);
        return (v == null || v.isBlank()) ? dflt : v;
    }
    private static int intEnv(String k, int dflt) {
        String v = System.getenv(k);
        return (v == null || v.isBlank()) ? dflt : Integer.parseInt(v.trim());
    }
    private static double doubleEnv(String k, double dflt) {
        String v = System.getenv(k);
        return (v == null || v.isBlank()) ? dflt : Double.parseDouble(v.trim());
    }
    private static boolean bool(String k, boolean dflt) {
        String v = System.getenv(k);
        return (v == null || v.isBlank()) ? dflt : Boolean.parseBoolean(v.trim());
    }
}
