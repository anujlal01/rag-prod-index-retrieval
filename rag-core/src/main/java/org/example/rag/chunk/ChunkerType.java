package org.example.rag.chunk;

/**
 * Enumeration defining the supported text chunking strategies in the pipeline.
 */
public enum ChunkerType { 
    /** Slices document into rigid windows based on word/token boundaries with a defined overlap. */
    FIXED, 
    /** Slices document dynamically at natural structural boundaries (paragraphs/sentences). */
    SEMANTIC 
}

