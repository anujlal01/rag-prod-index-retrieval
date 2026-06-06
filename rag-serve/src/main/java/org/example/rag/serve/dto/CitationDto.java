package org.example.rag.serve.dto;

/** A source actually cited in a generated answer, identified by its inline [n] marker. */
public record CitationDto(int marker, String title, String source) {}
