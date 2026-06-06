# Reranking

The first retrieval pass is fast but coarse because it uses a bi-encoder, which embeds the
query and each document separately and ahead of time. Reranking improves precision by running
a cross-encoder over the candidate set. A cross-encoder reads the query and a candidate chunk
together and scores their true relevance, which is far more accurate.

Cross-encoders are too slow to run over an entire corpus, so reranking is applied only to the
few dozen candidates returned by the first pass. The reranker then keeps the best handful of
chunks, typically three to eight, which become the context for generation. This pruning also
lowers cost, because fewer tokens are sent to the language model.
