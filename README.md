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

Indexing (heavy, scheduled) and serving (latency-sensitive, always-on) are separate runnables sharing
`rag-core`, so the daily re-index can never block live queries, and the two scale and fail independently.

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
