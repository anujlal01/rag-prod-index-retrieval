# Retrieval-Augmented Generation

Retrieval-Augmented Generation (RAG) connects a large language model to an external
knowledge base so it can answer questions using your own documents instead of relying
only on what it memorized during training. This reduces hallucination and lets you update
knowledge without retraining the model.

A RAG system has two phases. The offline indexing phase parses source documents, normalizes
the text, splits it into chunks, embeds each chunk into a vector, and stores those vectors
in a vector database. The online query phase embeds the user question, retrieves the most
relevant chunks, reranks them, removes duplicates, and asks the language model to generate a
grounded answer that cites its sources.

Grounding and citation are central to a trustworthy RAG system. The model is instructed to
answer only from the retrieved context and to attach a bracket marker such as [1] to every
claim, so a reader can trace each statement back to the source chunk it came from.
