# Vector Databases

A vector database stores high-dimensional embeddings and finds the nearest ones to a query
vector quickly. Exact nearest-neighbor search compares the query to every stored vector, which
is too slow at scale, so vector databases use approximate nearest-neighbor indexes such as HNSW
graphs that trade a small amount of accuracy for a large gain in speed.

Pinecone is a managed serverless vector database. It handles storage, indexing, scaling, and
metadata filtering behind a single API, so you upsert vectors and query them without operating
the index yourself. Metadata filtering is applied during the query, which lets you restrict a
search to documents a particular user is allowed to see before ranking by similarity.

Pinecone also supports hybrid search with sparse and dense vectors and offers managed reranking
and embedding models through its integrated inference feature.
