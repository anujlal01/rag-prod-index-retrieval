# Chunking Strategies

Chunking splits a document into retrieval units. The size of a chunk is a trade-off: chunks
that are too small lose surrounding context, while chunks that are too large dilute relevance
and waste the language model's context window.

Fixed-size chunking slices the text into windows of a fixed number of tokens, usually with a
small overlap between consecutive windows so that an idea spanning a boundary is not lost.
It is simple and predictable but can cut through the middle of a sentence.

Semantic chunking splits on meaning boundaries instead. It respects paragraph and sentence
boundaries, grouping whole sentences together up to a target size so a chunk never ends in
the middle of a thought. This usually produces more coherent passages than fixed-size windows.
