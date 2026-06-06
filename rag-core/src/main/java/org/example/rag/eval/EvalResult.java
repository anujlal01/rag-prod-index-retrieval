package org.example.rag.eval;

/**
 * Aggregated retrieval-quality metrics over a labeled set. All are averaged across the evaluated
 * queries. Higher is better for every metric (range 0..1).
 *
 * @param cases    number of labeled queries evaluated
 * @param k        the cutoff used for recall@k
 * @param recallAtK fraction of queries whose correct source appeared anywhere in the top-k
 * @param mrr      mean reciprocal rank — rewards ranking the correct source near the top
 * @param ndcg     normalized discounted cumulative gain — rewards best sources highest, with discounting
 */
public record EvalResult(int cases, int k, double recallAtK, double mrr, double ndcg) {
    @Override public String toString() {
        return String.format("cases=%d  recall@%d=%.3f  MRR=%.3f  nDCG=%.3f", cases, k, recallAtK, mrr, ndcg);
    }
}
