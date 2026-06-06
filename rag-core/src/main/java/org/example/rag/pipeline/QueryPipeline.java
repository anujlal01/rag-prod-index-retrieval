package org.example.rag.pipeline;

import org.example.rag.dedup.Deduplicator;
import org.example.rag.generate.Generator;
import org.example.rag.ground.CitationBuilder;
import org.example.rag.ground.GroundedPrompt;
import org.example.rag.model.Answer;
import org.example.rag.model.Citation;
import org.example.rag.model.RetrievedChunk;
import org.example.rag.rerank.Reranker;
import org.example.rag.retrieve.FreshnessFilter;
import org.example.rag.retrieve.Retriever;

import java.util.List;
import java.util.Map;

/**
 * Orchestrates the read-only answering flow used by the serving service:
 * <pre>
 *   question -> retrieve -> freshness filter -> rerank -> dedup -> ground &amp; cite -> generate -> answer
 * </pre>
 *
 * <p>The non-LLM portion is isolated in {@link #retrieveOnly} so the {@code /search} endpoint and the
 * evaluation harness can measure retrieval quality without paying for generation. {@link #ask} adds
 * grounding, the language-model call, and citation extraction on top.
 *
 * <p>Two size knobs shape the funnel: {@code candidateK} (how many chunks retrieval returns) and
 * {@code finalN} (how many survive reranking into the prompt).
 */
public class QueryPipeline {

    private final Retriever retriever;
    private final FreshnessFilter freshnessFilter;
    private final Reranker reranker;
    private final Deduplicator deduplicator;
    private final CitationBuilder citationBuilder;
    private final GroundedPrompt groundedPrompt;
    private final Generator generator;
    private final int candidateK;
    private final int finalN;

    public QueryPipeline(Retriever retriever, FreshnessFilter freshnessFilter, Reranker reranker,
                         Deduplicator deduplicator, CitationBuilder citationBuilder,
                         GroundedPrompt groundedPrompt, Generator generator,
                         int candidateK, int finalN) {
        this.retriever = retriever;
        this.freshnessFilter = freshnessFilter;
        this.reranker = reranker;
        this.deduplicator = deduplicator;
        this.citationBuilder = citationBuilder;
        this.groundedPrompt = groundedPrompt;
        this.generator = generator;
        this.candidateK = candidateK;
        this.finalN = finalN;
    }

    /**
     * Retrieval-only path: retrieve, drop stale/deprecated, rerank to the best few, de-duplicate.
     * No language model is called. Backs the {@code /search} endpoint and the eval harness.
     */
    public List<RetrievedChunk> retrieveOnly(String query, Map<String, String> filter) {
        List<RetrievedChunk> candidates = retriever.retrieve(query, filter, candidateK);
        List<RetrievedChunk> fresh = freshnessFilter.filter(candidates);
        List<RetrievedChunk> reranked = reranker.rerank(query, fresh, finalN);
        return deduplicator.dedup(reranked);
    }

    /**
     * Full path: run retrieval, build a numbered grounded prompt, call the language model, then
     * extract the citations the model actually used. Backs the {@code /ask} endpoint.
     */
    public Answer ask(String query, Map<String, String> filter) {
        List<RetrievedChunk> finalChunks = retrieveOnly(query, filter);
        CitationBuilder.Context ctx = citationBuilder.build(finalChunks);
        String prompt = groundedPrompt.build(query, ctx.text());
        String answerText = generator.generate(prompt);
        List<Citation> used = citationBuilder.usedIn(answerText, ctx.citations());
        return new Answer(answerText, used, finalChunks);
    }
}
