# Production RAG System

A Retrieval-Augmented Generation system over a managed vector store (Qdrant), built for incremental,
memory-bounded indexing and read-only, observable serving. It supports **dense-only** and **hybrid**
(dense + BM25) retrieval, selectable by configuration with no re-indexing.

See the companion design document for a plain-English explanation of every indexing and retrieval
step. This README covers structure, configuration, and how to run.

## Modules

| Module | What it is | Writes? |
|---|---|---|
| `rag-core` | All RAG logic as a library (parse, normalize, chunk, embed, store, retrieve, rerank, ground, generate, evaluate). No web framework, no `main`. | — |
| `rag-ingest-job` | Standalone batch runnable. `--worklist <file>` drives incremental ingestion. Run on a schedule, exits. | Yes |
| `rag-serve` | Read-only Spring Boot service: `/search`, `/ask`, `/healthz`, plus Prometheus metrics. | No |
| `rag-mcp-server` | Spring AI MCP server exposing four tools (`search`, `ingest_document`, `list_documents`, `get_document_chunks`) so any MCP-compatible LLM host can consume this RAG system without custom glue code. | Ingest only |

Indexing (heavy, scheduled) and serving (latency-sensitive, always-on) are separate runnables sharing
`rag-core`, so the daily re-index can never block live queries, and the two scale and fail independently.

## MCP Server — RAG as a Tool

`rag-mcp-server` exposes this RAG system as a [Model Context Protocol](https://modelcontextprotocol.io)
server. Any MCP-compatible host (Claude Desktop, a custom agent, VS Code) can connect to it and use the
four tools below without rebuilding retrieval logic.

The module depends only on `rag-core` — it reuses every existing service (retrieval, ingestion, Qdrant
client, Postgres ledger) with no duplication.

### Tools exposed

| Tool | Input | Output | Touches |
|---|---|---|---|
| `search` | `query` (string), `top_k` (int, default 5), `mode` (DENSE\|HYBRID, default HYBRID) | Ranked chunks — content, source doc, chunk index, score — as JSON string | Qdrant (read) |
| `ingest_document` | `file_path` (string) | Ingestion result: skipped / inserted / updated, plus chunk count | Qdrant + Postgres (write) |
| `list_documents` | `limit` (int, default 20) | Doc list — key, path, SHA-256 hash, chunk count, last ingested timestamp — as JSON string | Postgres (read) |
| `get_document_chunks` | `doc_key` (string) | All chunks for that document in order — content, chunk index, metadata — as JSON string | Qdrant (read) |

### Security note — `ingest_document`

`ingest_document` is the only write tool. Because the model supplies `file_path` as a string, the host
layer **must** validate the path before the call reaches the MCP server — the model should not freely
specify arbitrary filesystem paths. Recommended host-layer checks:

- Whitelist an allowed ingest directory (e.g. `RAG_INGEST_ALLOWED_DIR`).
- Reject any path containing `..` or pointing outside the allowed directory.
- The MCP server performs a secondary check server-side and returns `McpException` on violation.

The other three tools are read-only and carry no equivalent risk.

### Call flows

The diagrams below show how each tool call moves through the system. The key principle throughout:
**the model generates intent as text — the host/client executes it**. The model never directly touches
Qdrant, Postgres, or the filesystem.

---

#### `search` — hybrid RAG retrieval

```
User
 └─▶ Host (runs LLM)
       └─▶ Model (decides to call search tool)
             └─▶ Client (executes tool call)
                   └─▶ rag-mcp-server
                         └─▶ Qdrant  ──  hybrid dense+BM25 search, RRF fusion
                               └─▶ ranked chunks
                         └─▶ Client ◀── JSON: content, source, chunk index, score
                   └─▶ Model receives chunks, synthesises answer
 └─▶ User sees response
```

What the model controls: the query string, `top_k`, and `mode`.
What the model never touches: Qdrant directly, embeddings, RRF fusion — all handled inside `rag-mcp-server`.

---

#### `ingest_document` — incremental ingestion

```
User
 └─▶ Host (runs LLM)
       └─▶ Model (intent to ingest a file)
             └─▶ Host confirms (validates file_path against allowed directory — outside model)
                   └─▶ Client (executes tool call only after host validation passes)
                         └─▶ rag-mcp-server
                               └─▶ Ingestion pipeline (SHA-256 hash → skip/update/insert decision)
                                     └─▶ Qdrant  ──  delete-by-doc-key then upsert chunks
                                     └─▶ Postgres  ──  state ledger updated
                               └─▶ result: skipped | inserted | updated, chunk count
                   └─▶ Model receives result, reports to user
 └─▶ User sees outcome
```

The host validation step (path whitelisting) happens **before** the call reaches `rag-mcp-server`.
The server also performs a secondary path check and throws `McpException` on violation.
The model never sees or controls the path validation logic.

---

#### `list_documents` — discover ingested documents

```
User
 └─▶ Host (runs LLM)
       └─▶ Model (intent to list documents)
             └─▶ Client (executes tool call)
                   └─▶ rag-mcp-server
                         └─▶ Postgres  ──  query state ledger
                               └─▶ doc list: key, path, hash, chunk count, timestamp
                   └─▶ Model receives list, reports to user
 └─▶ User sees document inventory
```

Read-only. No confirmation needed. Useful when the model needs to discover what is in the knowledge
base before deciding what to search or ingest. Typically called before `search` or `get_document_chunks`
when the user asks about the corpus contents.

---

#### `get_document_chunks` — fetch all chunks for one document

```
User
 └─▶ Host (runs LLM)
       └─▶ Model (intent to read a specific document)
             └─▶ Client (executes tool call)
                   └─▶ rag-mcp-server
                         └─▶ Qdrant  ──  filter by doc_key, return all chunks in order
                               └─▶ chunks: content, chunk index, metadata
                   └─▶ Model receives all chunks, synthesises answer
 └─▶ User sees response
```

Read-only. Complements `search`: `search` finds relevant chunks across all documents; this tool reads
the entire content of one specific document. Use when the user wants to read a document in full rather
than search across the corpus.

### Architecture position

```
rag-parent
├── rag-core          (RAG library — shared by all modules, unchanged)
├── rag-ingest-job    (batch ingestion runnable, unchanged)
├── rag-serve         (Spring Boot REST service, unchanged)
└── rag-mcp-server    (Spring AI MCP server — depends on rag-core only)
```

`rag-mcp-server` is a peer module. It adds zero changes to the existing three modules.

### Transport

Configured via `application.yml` in `rag-mcp-server`. Default is `stdio` (for local Claude Desktop
use). Switch to `sse` for a remotely accessible server:

```yaml
spring:
  ai:
    mcp:
      server:
        transport: stdio   # or: sse
        port: 8090         # only used when transport: sse
```

### Run — MCP server (stdio, local)

```
java -jar rag-mcp-server/target/rag-mcp-server.jar
```

Point Claude Desktop at this jar in its MCP config. The four tools will appear automatically in the
model's available tool list via `list_tools` on startup.

## Key design points

- **One store does dense + sparse + fusion.** Qdrant holds a dense vector (HNSW kNN) and a server-side
  BM25 sparse vector (built-in IDF) per chunk, and fuses both with RRF in one query. Because Qdrant
  maintains corpus statistics itself, **incremental indexing is correct with no client-side BM25 fitting**
  — the central scalability fix over a naive implementation.
- **Bounded memory.** The ingestion job processes one document at a time and embeds/upserts chunks in
  small batches (`RAG_EMBED_BATCH_SIZE`), so peak memory is one batch — flat regardless of corpus size.
- **Incremental + restartable.** A Postgres ledger stores `doc_key -> content_hash -> version -> chunk_count`.
  Unchanged documents (same hash) are skipped; updated ones are **delete-by-doc-key then re-inserted**
  (no orphan chunks). State is recorded only *after* chunks are durably written, so a crashed run
  resumes on only the unfinished documents and re-running a worklist is safe.
- **Dense vs hybrid by config.** `RAG_RETRIEVAL_MODE=DENSE|HYBRID`. Indexing is identical for both, so
  switching needs no re-index. Default `HYBRID`.
- **Access control seam.** Chunks carry a `tenant` tag (optional second column in the worklist); pass a
  `filter` on queries to enforce row-level access — a user cannot retrieve what they aren't entitled to.
- **Offline stack for dev/tests.** `RAG_OFFLINE=true` swaps in a network-free stack (hashing embedder,
  in-memory store, lexical reranker, template generator, in-memory state) — no credentials, no network.

## Configuration

All functional config is via environment variables (one shared source of truth for both runnables).
See `.env.example` for the full list with defaults. Secrets (API keys, DB password) are only required
when `RAG_OFFLINE=false`.

Least privilege: give `rag-ingest-job` a Postgres user with write grants and `rag-serve` a read-only user.

## Build

```
mvn clean package
```

Produces `rag-ingest-job/target/rag-ingest-job.jar` (runnable) and `rag-serve/target/rag-serve.jar`
(Spring Boot executable).

## Run — offline demo (no credentials)

```
export RAG_OFFLINE=true
# Index the bundled sample docs:
printf "data/rag.md\ndata/chunking.md\ndata/hybrid_search.md\ndata/reranking.md\ndata/vector_databases.md\n" > /tmp/worklist.txt
java -jar rag-ingest-job/target/rag-ingest-job.jar --worklist /tmp/worklist.txt --chunker SEMANTIC
# Serve:
java -jar rag-serve/target/rag-serve.jar
# Ask:
curl -s localhost:8080/ask -H 'content-type: application/json' \
  -d '{"query":"How does reciprocal rank fusion work?"}'
```

## Run — live stack

Fill in `.env` (copy from `.env.example`) with Qdrant, OpenAI, Cohere, Anthropic, and Postgres
settings, set `RAG_OFFLINE=false`, then run the same commands. The ingest job creates the Qdrant
collection and Postgres table on first run.

## Evaluation

`eval/labeled_set.json` is a **placeholder** labeled set over the sample docs. Replace `relevantIds`
with real chunk ids or doc keys from your corpus. The `RetrievalEvaluator` computes recall@k, MRR, and
nDCG over the retrieval-only path (no LLM), suitable for CI regression checks on retrieval quality.

## Monitoring

`rag-serve` exposes Prometheus metrics at `/actuator/prometheus` (latency percentiles, request/error
counts per endpoint via Micrometer `@Timed`). Point Prometheus at that path.

## IMPORTANT — verification status

This code was written to the documented APIs of the external libraries but was **not compiled against
the cloud client jars** in the authoring environment (it had no network access to Maven Central or the
live services). The pure-Java logic (ingestion, retrieval, fusion, eval, config, in-memory adapters)
was compile-checked. Expect to:

- Pin dependency versions in the parent POM to what your environment supports.
- Verify the **Qdrant Java client** calls in `store/QdrantVectorStore.java` against your client version
  — the sparse-vector config, `QueryFactory`/`PrefetchQuery`, and `Fusion.RRF` builders are the most
  version-sensitive spots and are commented as such. Reference: https://github.com/qdrant/java-client
- Verify the **LangChain4j** model class/method names (OpenAI embeddings, Cohere scoring, Anthropic chat)
  against your LangChain4j version.

The architecture and the way these services are used are standard and correct; the final compile-and-run
happens in your environment.

## Tests

JUnit 5 tests live in `rag-core/src/test/java`, covering the offline-runnable logic: normalizer,
both chunkers, deprecation detector, worklist reader, deduplicator, hashing embedder, in-memory
store, freshness filter, hybrid retriever, ingestion-state store, the incremental ingestion service
(end-to-end with temp files), citation builder, grounded prompt, template generator, lexical reranker,
the full query pipeline, and the retrieval evaluator — 2–4 focused tests per class (happy path, edge,
boundary).

Run them with:

```
mvn test
```

The tests use only the offline stack (in-memory store, hashing embedder, template generator), so they
need no credentials or network. The cloud adapters (Qdrant, OpenAI, Cohere, Claude, Postgres) are
exercised by your live environment, not by these unit tests.
