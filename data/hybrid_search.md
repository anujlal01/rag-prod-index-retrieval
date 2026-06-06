# Hybrid Search

Hybrid search combines two kinds of retrieval. Dense vector search captures semantic meaning,
so it can match a question to a passage even when they share no words. Sparse keyword search,
such as BM25, matches exact terms, proper nouns, and identifiers that dense search sometimes
misses.

To combine the two ranked lists, Reciprocal Rank Fusion gives each result a score equal to the
sum of one divided by a constant plus its rank in each list. This fuses the rankings fairly
without needing the raw scores from the two systems to be on the same scale.

A common production pitfall is that BM25 scores and dense cosine scores are not normalized to
the same range, so without explicit weighting the sparse component can dominate the merged
result. Reciprocal Rank Fusion sidesteps this because it uses ranks rather than raw scores.
