package org.example.rag.pipeline;

import org.example.rag.dedup.Deduplicator;
import org.example.rag.embed.HashingEmbeddingProvider;
import org.example.rag.generate.TemplateGenerator;
import org.example.rag.ground.CitationBuilder;
import org.example.rag.ground.GroundedPrompt;
import org.example.rag.model.Answer;
import org.example.rag.model.Chunk;
import org.example.rag.model.RetrievedChunk;
import org.example.rag.model.UpsertItem;
import org.example.rag.rerank.LexicalReranker;
import org.example.rag.retrieve.FreshnessFilter;
import org.example.rag.retrieve.HybridRetriever;
import org.example.rag.retrieve.VersionOracle;
import org.example.rag.store.InMemoryVectorStore;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exercises the entire read path offline: retrieve -> freshness -> rerank -> dedup -> ground ->
 * generate -> answer, using the network-free stack. Confirms both {@code retrieveOnly} and {@code ask}.
 */
class QueryPipelineTest {

    private final HashingEmbeddingProvider embedder = new HashingEmbeddingProvider(128);

    private QueryPipeline pipeline() {
        InMemoryVectorStore store = new InMemoryVectorStore();
        store.upsert(List.of(
                upsert("rag#0", "rag", "Retrieval augmented generation combines search with a language model."),
                upsert("rrf#0", "rrf", "Reciprocal rank fusion merges ranked lists by their position."),
                upsert("vec#0", "vec", "A vector database stores embeddings for nearest neighbour search.")));

        HybridRetriever retriever = new HybridRetriever(embedder, store, HybridRetriever.Mode.HYBRID);
        return new QueryPipeline(
                retriever,
                new FreshnessFilter(VersionOracle.alwaysLatest()),
                new LexicalReranker(),
                new Deduplicator(0.85),
                new CitationBuilder(),
                new GroundedPrompt(),
                new TemplateGenerator(),
                /*candidateK*/ 10, /*finalN*/ 3);
    }

    private UpsertItem upsert(String id, String docKey, String text) {
        Map<String, String> meta = new HashMap<>();
        meta.put("doc_key", docKey);
        return new UpsertItem(new Chunk(id, docKey, docKey, "s", 0, text, meta), embedder.embed(text));
    }

    @Test
    void test_retrieveOnly_returnsRankedChunks() {
        List<RetrievedChunk> hits = pipeline().retrieveOnly("what is reciprocal rank fusion", null);
        assertFalse(hits.isEmpty());
        assertTrue(hits.size() <= 3); // capped at finalN
    }

    @Test
    void test_ask_returnsGroundedAnswerWithContext() {
        Answer answer = pipeline().ask("what is reciprocal rank fusion", null);
        assertNotNull(answer.text());
        assertFalse(answer.text().isBlank());
        assertFalse(answer.used().isEmpty()); // chunks were provided as context
    }

    @Test
    void test_ask_emptyStoreAbstains() {
        InMemoryVectorStore empty = new InMemoryVectorStore();
        HybridRetriever retriever = new HybridRetriever(embedder, empty, HybridRetriever.Mode.HYBRID);
        QueryPipeline p = new QueryPipeline(retriever, new FreshnessFilter(VersionOracle.alwaysLatest()),
                new LexicalReranker(), new Deduplicator(0.85), new CitationBuilder(),
                new GroundedPrompt(), new TemplateGenerator(), 10, 3);
        Answer a = p.ask("anything at all", null);
        assertTrue(a.text().toLowerCase().contains("don't have enough information"));
    }
}
