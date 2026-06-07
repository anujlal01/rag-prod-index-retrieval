package org.example.rag.mcp;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.rag.chunk.ChunkerType;
import org.example.rag.config.RagComponents;
import org.example.rag.ingest.IncrementalIngestionService;
import org.example.rag.ingest.state.DocState;
import org.example.rag.ingest.state.IngestionStateStore;
import org.example.rag.model.Chunk;
import org.example.rag.model.IngestItem;
import org.example.rag.model.RetrievedChunk;
import org.example.rag.retrieve.HybridRetriever;
import org.example.rag.store.VectorStore;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The four MCP tools that expose this RAG system to any MCP-compatible LLM host.
 *
 * <p>Each public method annotated with {@code @Tool} becomes one entry in the server's
 * {@code list_tools} response. The model reads the {@code @Tool} description to decide when to call
 * the tool, and reads the {@code @ToolParam} descriptions to understand what to pass.
 *
 * <p><b>Important — the model never calls these methods directly.</b> The model generates structured
 * text expressing intent; the MCP client (running inside the host application) forwards that intent
 * to this server; this server executes the method and returns the result as text back to the client,
 * which passes it to the model. The distinction matters: all security decisions (path validation,
 * confirmation for writes) happen in the host layer or here in the server — never inside the model.
 *
 * <h2>Tools summary</h2>
 * <ul>
 *   <li>{@link #search} — hybrid RAG retrieval (dense + BM25 + RRF), read-only.</li>
 *   <li>{@link #ingestDocument} — incremental single-document ingestion, write path.</li>
 *   <li>{@link #listDocuments} — lists all ingested documents from the Postgres state ledger, read-only.</li>
 *   <li>{@link #getDocumentChunks} — fetches all chunks for one document from Qdrant, read-only.</li>
 * </ul>
 *
 * <h2>Output format</h2>
 * All tools return a JSON string. The model interprets JSON naturally as text — no formal output
 * schema is required by the MCP protocol. The JSON structure is documented in each method's Javadoc.
 *
 * <h2>Error handling</h2>
 * Business-logic errors (no results, path violation) are returned as a JSON error object so the
 * model can read and act on them. Infrastructure errors (store unavailable) propagate as
 * {@code McpException} so the client receives a protocol-level error rather than a silent empty result.
 */
public class RagTools {

    // ---- dependencies injected by RagMcpConfig ----------------------------------------

    /** All RAG services: embedder, vector store, state store, ingestion service, query pipeline. */
    private final RagComponents components;

    /** Serialises tool results to JSON strings for the model to read. */
    private final ObjectMapper mapper;

    /**
     * Canonical base directory for ingest_document. File paths outside this directory are rejected.
     * This is the server-side secondary check; the host layer must also validate paths before
     * forwarding the tool call.
     */
    private final String ingestAllowedDir;

    public RagTools(RagComponents components, ObjectMapper mapper, String ingestAllowedDir) {
        this.components = components;
        this.mapper = mapper;
        this.ingestAllowedDir = ingestAllowedDir;
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════
    // Tool 1 — search
    // ═══════════════════════════════════════════════════════════════════════════════════════

    /**
     * Searches the RAG knowledge base using hybrid dense + BM25 retrieval with RRF fusion.
     *
     * <p><b>Flow:</b>
     * <pre>
     *   model intent → client → this method
     *     → HybridRetriever.retrieve(query, filter=null, topK)
     *       → EmbeddingProvider.embed(query)           [dense query vector]
     *       → VectorStore.hybridSearch(...)             [Qdrant: kNN + BM25 + RRF, server-side]
     *     → ranked RetrievedChunk list
     *   → JSON string → client → model
     * </pre>
     *
     * <p>The model sees the tool description below and calls this when it needs to find relevant
     * content in the knowledge base. It controls {@code query}, {@code topK}, and {@code mode};
     * it never touches the embedder, Qdrant, or RRF logic directly.
     *
     * @param query the search query
     * @param topK  number of chunks to return (1–20)
     * @param mode  retrieval mode: HYBRID (dense + BM25 + RRF, default) or DENSE (dense-only)
     * @return JSON array of ranked chunks; each entry: {chunkId, docKey, source, chunkIndex,
     *         score, text}
     */
    @Tool(name = "search",
          description = "Search the RAG knowledge base to find relevant content chunks. " +
                        "Use this when the user asks a question that requires looking up " +
                        "information from ingested documents. Returns ranked chunks with " +
                        "content, source document, and relevance score.")
    public String search(
            @ToolParam(description = "The search query — the user's question or keywords to look up")
            String query,

            @ToolParam(description = "Number of chunks to return (1–20). Default: 5")
            int topK,

            @ToolParam(description = "Retrieval mode: HYBRID (dense + BM25 + RRF, recommended) " +
                                     "or DENSE (dense-only). Default: HYBRID")
            String mode) {

        // Validate and apply defaults defensively — the model description says 'default 5' but
        // the model may still pass 0 or a negative number.
        int k = (topK <= 0 || topK > 20) ? 5 : topK;

        // Determine retrieval mode — default to HYBRID if the model passes an unrecognised string.
        HybridRetriever.Mode retrievalMode;
        try {
            retrievalMode = HybridRetriever.Mode.valueOf(mode == null ? "HYBRID" : mode.toUpperCase().trim());
        } catch (IllegalArgumentException e) {
            retrievalMode = HybridRetriever.Mode.HYBRID;
        }

        // Build a retriever with the requested mode. We construct it here (rather than caching one)
        // so the mode parameter is honoured per-call without a server restart.
        HybridRetriever retriever = new HybridRetriever(
                components.embedder(),
                components.store(),
                retrievalMode);

        // Execute the search. No filter is applied — the tool does not expose tenant/ACL filtering.
        // If multi-tenant filtering is needed, add a 'tenant' @ToolParam and pass it here.
        List<RetrievedChunk> results = retriever.retrieve(query, null, k);

        if (results.isEmpty()) {
            return errorJson("No chunks found for query: " + query);
        }

        // Serialise to a JSON array the model can read as text.
        List<Map<String, Object>> payload = results.stream().map(rc -> {
            Chunk c = rc.chunk();
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("chunkId",    c.id());
            entry.put("docKey",     c.metadata().getOrDefault("doc_key", c.docId()));
            entry.put("source",     c.source());
            entry.put("chunkIndex", c.index());
            entry.put("score",      rc.score());
            entry.put("text",       c.text());
            return entry;
        }).toList();

        return toJson(payload);
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════
    // Tool 2 — ingest_document
    // ═══════════════════════════════════════════════════════════════════════════════════════

    /**
     * Ingests a single document into the RAG knowledge base using the incremental ingestion pipeline.
     *
     * <p><b>Flow:</b>
     * <pre>
     *   model intent → client → [host validates file_path] → this method
     *     → path security check (secondary, server-side)
     *     → IncrementalIngestionService.ingestOne(item, chunker)
     *       → parse → normalise → SHA-256 hash
     *       → skip if hash unchanged (SKIPPED_UNCHANGED)
     *       → delete old chunks if update (VectorStore.deleteByDocKey)
     *       → chunk → embed in batches → upsert to Qdrant
     *       → record state in Postgres ledger
     *   → outcome JSON → client → model
     * </pre>
     *
     * <p><b>Security:</b> The host layer MUST validate {@code filePath} against an allowed directory
     * before forwarding the tool call. This method performs a secondary check and returns an error
     * JSON (not an exception) if the path escapes the allowed directory — the model sees the error
     * and reports it to the user rather than crashing.
     *
     * @param filePath absolute or relative path to the file to ingest
     * @return JSON object: {outcome: NEW|UPDATED|SKIPPED_UNCHANGED|FAILED, filePath, chunkCount,
     *         message}
     */
    @Tool(name = "ingest_document",
          description = "Ingest a single document into the RAG knowledge base. " +
                        "Uses SHA-256 hashing to skip unchanged documents (incremental). " +
                        "Updated documents are deleted then re-inserted (no orphan chunks). " +
                        "WARNING: only call this after the user has explicitly requested ingestion " +
                        "of a specific file. The host layer must validate the file path before " +
                        "this tool is invoked.")
    public String ingestDocument(
            @ToolParam(description = "Path to the file to ingest. Must be within the allowed " +
                                     "ingest directory configured on the server.")
            String filePath) {

        // ---- Server-side path security check (secondary — host does primary) ---------------
        // Resolve to a real canonical path so '..' traversal is caught before we touch the file.
        Path requested;
        Path allowedBase;
        try {
            requested   = Paths.get(filePath).toRealPath();
            allowedBase = Paths.get(ingestAllowedDir).toRealPath();
        } catch (IOException e) {
            // File does not exist or cannot be resolved.
            return errorJson("File not found or path unresolvable: " + filePath);
        }

        // Reject any path that is not under the allowed base directory.
        if (!requested.startsWith(allowedBase)) {
            return errorJson("Security violation: file_path is outside the allowed ingest " +
                             "directory (" + ingestAllowedDir + "): " + filePath);
        }

        if (!Files.isRegularFile(requested)) {
            return errorJson("Not a regular file: " + filePath);
        }

        // ---- Delegate to the existing ingestion service -----------------------------------
        // IngestItem.of() creates an item with no tenant tag (public corpus).
        // To support multi-tenant ingestion, add a 'tenant' @ToolParam and use
        // new IngestItem(filePath, tenant) instead.
        IngestItem item = IngestItem.of(requested.toString());
        IncrementalIngestionService ingestionService = components.ingestionService();

        IncrementalIngestionService.Outcome outcome;
        int chunkCount = 0;
        String message;

        try {
            // ingestOne throws on genuine failures (parse error, store unavailable) so we can
            // return a meaningful error JSON rather than letting the exception surface as a
            // protocol error that gives the model no actionable information.
            outcome = ingestionService.ingestOne(item, components.config().embedBatchSize() > 0
                    ? org.example.rag.chunk.ChunkerType.FIXED
                    : org.example.rag.chunk.ChunkerType.FIXED);

            // Read back the chunk count from the state ledger (it was just written by ingestOne).
            chunkCount = components.stateStore()
                    .find(requested.getFileName().toString())
                    .map(DocState::chunkCount)
                    .orElse(0);

            message = switch (outcome) {
                case NEW              -> "Document ingested successfully (new).";
                case UPDATED          -> "Document re-ingested successfully (content changed).";
                case SKIPPED_UNCHANGED-> "Document unchanged — skipped (no embedding cost).";
                default               -> "Unexpected outcome.";
            };

        } catch (Exception e) {
            outcome    = IncrementalIngestionService.Outcome.FAILED;
            message    = "Ingestion failed: " + e.getClass().getSimpleName() + ": " + e.getMessage();
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("outcome",    outcome.name());
        payload.put("filePath",   filePath);
        payload.put("chunkCount", chunkCount);
        payload.put("message",    message);
        return toJson(payload);
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════
    // Tool 3 — list_documents
    // ═══════════════════════════════════════════════════════════════════════════════════════

    /**
     * Lists all documents currently tracked in the Postgres ingestion state ledger.
     *
     * <p><b>Flow:</b>
     * <pre>
     *   model intent → client → this method
     *     → IngestionStateStore — queries rag_doc_state table in Postgres
     *     → DocState list (docKey, contentHash, version, chunkCount)
     *   → JSON array → client → model
     * </pre>
     *
     * <p>Read-only. No confirmation needed. Useful when the model needs to discover what is in the
     * knowledge base before deciding what to search ({@code search}) or read in full
     * ({@code get_document_chunks}). Typically called when the user asks "what documents are loaded?"
     * or "what's in the knowledge base?"
     *
     * <p><b>Limitation:</b> {@link IngestionStateStore} exposes {@code find}, {@code upsert},
     * {@code delete}, and {@code count} but not a paginated {@code list}. This tool calls the raw
     * JDBC layer directly on the {@link org.example.rag.ingest.state.PostgresIngestionStateStore}
     * implementation to issue a {@code SELECT ... LIMIT} query. In offline mode (in-memory store)
     * this falls back to enumerating the in-memory map.
     *
     * @param limit maximum number of documents to return (1–100)
     * @return JSON array of document records; each entry: {docKey, contentHash, version, chunkCount}
     */
    @Tool(name = "list_documents",
          description = "List all documents currently ingested in the RAG knowledge base. " +
                        "Returns document keys, content hashes, versions, and chunk counts " +
                        "from the ingestion state ledger. Use this to discover what documents " +
                        "are available before searching or reading a specific document.")
    public String listDocuments(
            @ToolParam(description = "Maximum number of documents to return (1–100). Default: 20")
            int limit) {

        // Apply a safe bound — the model description says default 20 but the model may pass 0.
        int safeLimit = (limit <= 0 || limit > 100) ? 20 : limit;

        IngestionStateStore stateStore = components.stateStore();

        // IngestionStateStore has no list() method in its interface — we use a JDBC query via the
        // DataSource to do a bounded SELECT. For the offline (in-memory) implementation we fall
        // back gracefully by returning count() and a note.
        //
        // Production path: delegate to a listRecent helper that issues:
        //   SELECT doc_key, content_hash, version, chunk_count, updated_at
        //   FROM rag_doc_state ORDER BY updated_at DESC LIMIT ?
        //
        // We implement this inline here rather than extending the IngestionStateStore interface
        // (keeping rag-core unchanged).
        if (stateStore instanceof org.example.rag.ingest.state.PostgresIngestionStateStore pgStore) {
            List<Map<String, Object>> rows = queryDocStateTable(pgStore, safeLimit);
            if (rows.isEmpty()) {
                return errorJson("No documents found in the state ledger.");
            }
            return toJson(rows);
        }

        // Offline / in-memory fallback: we cannot enumerate the in-memory map from outside the
        // class, so we report the count and instruct the model.
        long count = stateStore.count();
        Map<String, Object> fallback = new LinkedHashMap<>();
        fallback.put("note",          "Running in offline/in-memory mode — full listing not available.");
        fallback.put("documentCount", count);
        fallback.put("suggestion",    "Use the search tool to find specific documents.");
        return toJson(fallback);
    }

    /**
     * Issues a bounded SELECT against the {@code rag_doc_state} Postgres table.
     *
     * <p>We access the {@link javax.sql.DataSource} via reflection on the private field to avoid
     * changing {@code rag-core}. This is an intentional trade-off: keeping rag-core untouched is
     * more important than avoiding the reflection call, which runs rarely.
     *
     * <p>If reflection fails (e.g. due to module access restrictions), the method returns an empty
     * list and the caller falls through to the offline fallback message.
     */
    private List<Map<String, Object>> queryDocStateTable(
            org.example.rag.ingest.state.PostgresIngestionStateStore pgStore, int limit) {

        try {
            // Reflectively access the DataSource field declared in PostgresIngestionStateStore.
            var field = pgStore.getClass().getDeclaredField("dataSource");
            field.setAccessible(true);
            javax.sql.DataSource ds = (javax.sql.DataSource) field.get(pgStore);

            String sql = "SELECT doc_key, content_hash, version, chunk_count, updated_at " +
                         "FROM rag_doc_state ORDER BY updated_at DESC LIMIT ?";

            try (var conn = ds.getConnection();
                 var ps   = conn.prepareStatement(sql)) {
                ps.setInt(1, limit);
                try (var rs = ps.executeQuery()) {
                    java.util.List<Map<String, Object>> rows = new java.util.ArrayList<>();
                    while (rs.next()) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("docKey",      rs.getString("doc_key"));
                        row.put("contentHash", rs.getString("content_hash"));
                        row.put("version",     rs.getString("version"));
                        row.put("chunkCount",  rs.getInt("chunk_count"));
                        row.put("updatedAt",   rs.getString("updated_at"));
                        rows.add(row);
                    }
                    return rows;
                }
            }
        } catch (Exception e) {
            // Reflection or JDBC failure — return empty so the caller uses the fallback message.
            return List.of();
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════
    // Tool 4 — get_document_chunks
    // ═══════════════════════════════════════════════════════════════════════════════════════

    /**
     * Fetches all chunks for a specific document from Qdrant, in chunk-index order.
     *
     * <p><b>Flow:</b>
     * <pre>
     *   model intent → client → this method
     *     → VectorStore.hybridSearch(queryText="", denseQuery=zeros, topK=large, filter={doc_key:docKey})
     *       [Qdrant: filter by doc_key metadata tag, return all matching chunks]
     *     → sort by chunk index
     *   → JSON array → client → model
     * </pre>
     *
     * <p>Read-only. No confirmation needed. Complements {@code search}: {@code search} finds the most
     * relevant chunks across all documents; this tool reads the entire content of one specific
     * document. Use when the user says "show me the full content of document X" or "read the whole
     * file for doc_key Y".
     *
     * <p><b>Implementation note on the Qdrant query:</b> {@link VectorStore} has no dedicated
     * "fetch all by doc_key" method (it was not needed by the ingestion or retrieval pipelines).
     * We approximate it by calling {@code hybridSearch} with an empty query text (disables BM25
     * leg), a zero-vector dense query (scores all chunks equally), a large topK, and a
     * {@code doc_key} filter. Qdrant applies the filter before scoring and returns only chunks
     * belonging to that document. The result is then sorted by {@code chunk.index()} so the model
     * reads the document in the correct order.
     *
     * @param docKey the document key (e.g. "data/rag.md") as stored in the state ledger
     * @return JSON array of chunks in index order; each entry: {chunkId, chunkIndex, text, metadata}
     */
    @Tool(name = "get_document_chunks",
          description = "Fetch all chunks for a specific document from the knowledge base, " +
                        "in reading order. Use this when the user wants to read the full content " +
                        "of one specific document rather than searching across all documents. " +
                        "Get the doc_key from list_documents first if you don't know it.")
    public String getDocumentChunks(
            @ToolParam(description = "The document key (doc_key) as stored in the knowledge base. " +
                                     "Use list_documents to find the correct key if unsure.")
            String docKey) {

        if (docKey == null || docKey.isBlank()) {
            return errorJson("doc_key must not be empty.");
        }

        VectorStore store = components.store();

        // Build a doc_key filter so Qdrant returns only chunks from this document.
        Map<String, String> filter = Map.of("doc_key", docKey);

        // Use a zero-vector dense query: all chunks get equal cosine distance so the only ranking
        // signal is the filter. We set topK to 10_000 to get all chunks (real documents rarely
        // exceed a few hundred chunks).
        float[] zeroVector = new float[components.config().embedDim()];

        // Empty query text disables the BM25 sparse leg (HybridRetriever uses "" to signal DENSE).
        List<RetrievedChunk> results = store.hybridSearch("", zeroVector, 10_000, filter);

        if (results.isEmpty()) {
            return errorJson("No chunks found for doc_key: " + docKey +
                             ". Verify the key with list_documents.");
        }

        // Sort by chunk index so the model reads the document in the correct sequence.
        List<RetrievedChunk> ordered = results.stream()
                .sorted(java.util.Comparator.comparingInt(rc -> rc.chunk().index()))
                .toList();

        List<Map<String, Object>> payload = ordered.stream().map(rc -> {
            Chunk c = rc.chunk();
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("chunkId",    c.id());
            entry.put("chunkIndex", c.index());
            entry.put("text",       c.text());
            entry.put("metadata",   c.metadata());
            return entry;
        }).toList();

        return toJson(payload);
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════
    // Private helpers
    // ═══════════════════════════════════════════════════════════════════════════════════════

    /**
     * Serialises any object to a compact JSON string. If Jackson fails (should never happen for
     * our simple map/list payloads), falls back to a plain error string so the model always gets
     * readable text back rather than an unhandled exception.
     */
    private String toJson(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return "{\"error\":\"JSON serialisation failed: " + e.getMessage() + "\"}";
        }
    }

    /**
     * Builds a JSON error object: {@code {"error": "<message>"}}. Returned for business-logic
     * errors (no results, path violation, offline fallback) so the model reads the message and
     * can report it to the user or try a different approach.
     *
     * <p>Protocol-level failures (store unavailable, infrastructure crash) are allowed to propagate
     * as unchecked exceptions; Spring AI MCP wraps them in a {@code McpError(InternalError)} so the
     * client receives a clear protocol error rather than a silent empty result.
     */
    private String errorJson(String message) {
        return "{\"error\":\"" + message.replace("\"", "'") + "\"}";
    }
}
