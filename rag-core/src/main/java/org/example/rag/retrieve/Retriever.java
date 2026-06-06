package org.example.rag.retrieve;

import org.example.rag.model.RetrievedChunk;

import java.util.List;
import java.util.Map;

/**
 * Turns a user query into a ranked list of candidate chunks from the vector store. This is the first
 * stage of the answering pipeline. Implementations decide whether to use dense search only or hybrid
 * (dense + sparse) search; either way the store performs the heavy lifting and any fusion.
 */
public interface Retriever {

    /**
     * @param query  the raw user query
     * @param filter exact key=value metadata constraints (tenant/ACL, source type, ...); may be null
     * @param topK   how many candidate chunks to return
     * @return ranked candidate chunks, best first
     */
    List<RetrievedChunk> retrieve(String query, Map<String, String> filter, int topK);
}
