package org.example.rag.eval;

import org.example.rag.dedup.Deduplicator;
import org.example.rag.embed.HashingEmbeddingProvider;
import org.example.rag.generate.TemplateGenerator;
import org.example.rag.ground.CitationBuilder;
import org.example.rag.ground.GroundedPrompt;
import org.example.rag.model.Chunk;
import org.example.rag.model.UpsertItem;
import org.example.rag.pipeline.QueryPipeline;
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

/** Verifies the metric math: a perfectly-retrievable set scores 1.0; metrics stay within [0,1]. */
class RetrievalEvaluatorTest {

    private final HashingEmbeddingProvider embedder = new HashingEmbeddingProvider(128);

    private QueryPipeline pipeline() {
        InMemoryVectorStore store = new InMemoryVectorStore();
        store.upsert(List.of(
                upsert("rrf#0", "rrf", "reciprocal rank fusion merges ranked lists by position"),
                upsert("vec#0", "vec", "vector database stores embeddings for nearest neighbour search")));
        HybridRetriever retriever = new HybridRetriever(embedder, store, HybridRetriever.Mode.HYBRID);
        return new QueryPipeline(retriever, new FreshnessFilter(VersionOracle.alwaysLatest()),
                new LexicalReranker(), new Deduplicator(0.85), new CitationBuilder(),
                new GroundedPrompt(), new TemplateGenerator(), 10, 5);
    }

    private UpsertItem upsert(String id, String docKey, String text) {
        Map<String, String> meta = new HashMap<>();
        meta.put("doc_key", docKey);
        return new UpsertItem(new Chunk(id, docKey, docKey, "s", 0, text, meta), embedder.embed(text));
    }

    @Test
    void test_evaluate_perfectRetrievalScoresHigh() {
        RetrievalEvaluator evaluator = new RetrievalEvaluator(pipeline(), 5);
        // The query closely matches the rrf chunk; its doc_key is the relevant id.
        List<EvalCase> cases = List.of(
                new EvalCase("reciprocal rank fusion merges ranked lists", List.of("rrf"), null));
        EvalResult r = evaluator.evaluate(cases);
        assertEquals(1.0, r.recallAtK(), 1e-9); // found in top-k
        assertTrue(r.mrr() > 0.0 && r.mrr() <= 1.0);
        assertTrue(r.ndcg() >= 0.0 && r.ndcg() <= 1.0);
    }

    @Test
    void test_evaluate_unmatchedQueryScoresZeroRecall() {
        RetrievalEvaluator evaluator = new RetrievalEvaluator(pipeline(), 5);
        // Relevant id that does not exist -> nothing correct can be retrieved.
        List<EvalCase> cases = List.of(new EvalCase("some query", List.of("does-not-exist"), null));
        assertEquals(0.0, evaluator.evaluate(cases).recallAtK(), 1e-9);
    }
}
