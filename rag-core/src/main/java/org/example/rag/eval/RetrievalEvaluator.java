package org.example.rag.eval;

import org.example.rag.model.RetrievedChunk;
import org.example.rag.pipeline.QueryPipeline;

import java.util.List;
import java.util.Set;

/**
 * Offline retrieval-quality harness. It runs each labeled {@link EvalCase} through the retrieval
 * path (no language model, via {@link QueryPipeline#retrieveOnly}) and scores how well the correct
 * sources were retrieved, then averages across cases.
 *
 * <p>This measures <b>quality</b>, which is separate from the service's operational <b>health</b>
 * (latency/errors, handled by monitoring). It is meant to run in CI: if a change — a different
 * embedding model, chunk size, or dense-vs-hybrid mode — quietly hurts retrieval, the metrics drop
 * and the regression is caught before shipping.
 *
 * <p>Metrics computed:
 * <ul>
 *   <li><b>recall@k</b> — for what fraction of queries did a correct source appear in the top-k?</li>
 *   <li><b>MRR</b> — mean of 1/(rank of the first correct source); rewards ranking it near the top.</li>
 *   <li><b>nDCG</b> — discounted cumulative gain normalized by the ideal ordering; rewards putting
 *       the best sources highest, with diminishing credit further down.</li>
 * </ul>
 *
 * <p>A retrieved chunk counts as correct if its chunk id OR its {@code doc_key} is in the case's
 * relevant-id set, so labels can be written at chunk or document granularity.
 */
public class RetrievalEvaluator {

    private final QueryPipeline pipeline;
    private final int k;

    public RetrievalEvaluator(QueryPipeline pipeline, int k) {
        this.pipeline = pipeline;
        this.k = k;
    }

    /** Runs all cases and returns averaged metrics. */
    public EvalResult evaluate(List<EvalCase> cases) {
        double sumRecall = 0, sumMrr = 0, sumNdcg = 0;
        for (EvalCase c : cases) {
            List<RetrievedChunk> hits = pipeline.retrieveOnly(c.query(), c.filter());
            Set<String> relevant = Set.copyOf(c.relevantIds());

            sumRecall += recallAtK(hits, relevant, k);
            sumMrr += reciprocalRank(hits, relevant);
            sumNdcg += ndcgAtK(hits, relevant, k);
        }
        int n = Math.max(1, cases.size());
        return new EvalResult(cases.size(), k, sumRecall / n, sumMrr / n, sumNdcg / n);
    }

    /** 1.0 if any correct source is in the top-k, else 0.0 (binary recall per query, averaged outside). */
    private double recallAtK(List<RetrievedChunk> hits, Set<String> relevant, int k) {
        int limit = Math.min(k, hits.size());
        for (int i = 0; i < limit; i++) if (isRelevant(hits.get(i), relevant)) return 1.0;
        return 0.0;
    }

    /** 1/(rank of first correct source), 1-based; 0 if none retrieved. */
    private double reciprocalRank(List<RetrievedChunk> hits, Set<String> relevant) {
        for (int i = 0; i < hits.size(); i++) if (isRelevant(hits.get(i), relevant)) return 1.0 / (i + 1);
        return 0.0;
    }

    /** nDCG@k with binary relevance (gain 1 for a correct source, 0 otherwise). */
    private double ndcgAtK(List<RetrievedChunk> hits, Set<String> relevant, int k) {
        int limit = Math.min(k, hits.size());
        double dcg = 0;
        for (int i = 0; i < limit; i++) {
            if (isRelevant(hits.get(i), relevant)) dcg += 1.0 / (Math.log(i + 2) / Math.log(2)); // log2(rank+1)
        }
        // Ideal DCG: all relevant items packed at the top, capped at k and at the number of relevant items.
        int ideal = Math.min(k, relevant.size());
        double idcg = 0;
        for (int i = 0; i < ideal; i++) idcg += 1.0 / (Math.log(i + 2) / Math.log(2));
        return idcg == 0 ? 0 : dcg / idcg;
    }

    /** A hit is relevant if its chunk id or its document key is in the labeled relevant set. */
    private boolean isRelevant(RetrievedChunk rc, Set<String> relevant) {
        if (relevant.contains(rc.chunk().id())) return true;
        String docKey = rc.chunk().metadata().getOrDefault("doc_key", rc.chunk().docId());
        return relevant.contains(docKey);
    }
}
