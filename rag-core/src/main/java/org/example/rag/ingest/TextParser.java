package org.example.rag.ingest;

import org.example.rag.model.RagDocument;
import org.example.rag.model.SourceType;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Reads local text or markdown (.txt / .md) files.
 * Infers the document title from the file base name (minus file extensions).
 */
public class TextParser implements Parser {

    @Override
    public RagDocument parse(String locator) throws Exception {
        Path path = Path.of(locator);
        
        // Read the entire file content into an in-memory String
        String text = Files.readString(path);
        
        // Resolve filename, strip file extension to determine document title
        String fileName = path.getFileName().toString();
        String title = fileName.replaceFirst("\\.[^.]+$", "");
        String id = "text:" + title;
        
        // Map the last modified file timestamp (in milliseconds) to act as the document version
        String version = String.valueOf(Files.getLastModifiedTime(path).toMillis());
        
        // Build the structured RagDocument
        return new RagDocument(id, title, path.toAbsolutePath().toString(),
                SourceType.TEXT, text,
                Map.of("source_type", "text", "doc_key", id, "version", version));
    }
}

