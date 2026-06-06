package org.example.rag.normalize;

import java.text.Normalizer.Form;
import java.util.regex.Pattern;

/**
 * Stage 2 of indexing: cleans extracted text so each passage reads cleanly.
 * Deliberately preserves case and natural punctuation because dense embedding models
 * are trained on natural grammar structure and context.
 */
public class Normalizer {

    // Matches runs of horizontal whitespace (spaces, tabs, vertical tabs, form feeds, carriage returns)
    private static final Pattern MULTI_SPACE   = Pattern.compile("[ \\t\\x0B\\f\\r]+");
    
    // Matches 3 or more consecutive newlines to collapse empty spaces
    private static final Pattern MULTI_NEWLINE = Pattern.compile("\\n{3,}");
    
    // Matches word-break hyphen at end of line (e.g. "inter-\nnational" -> "international")
    // Captures the letter before the hyphen ($1) and the letter after the newline ($2)
    private static final Pattern HYPHEN_BREAK  = Pattern.compile("(\\p{L})-\\n(\\p{L})");

    /**
     * Cleans up formatting artifacts from document extraction.
     *
     * @param raw Raw text content from the parser.
     * @return Normalized string.
     */
    public String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        
        // Step 1: Normalize unicode characters to canonical composition form (NFC).
        // Resolves split glyphs (e.g. combined accents vs individual characters).
        String t = java.text.Normalizer.normalize(raw, Form.NFC);
        
        // Step 2: Replace non-breaking space characters (\u00A0) with standard space characters
        t = t.replace('\u00A0', ' ');
        
        // Step 3: Rejoin words split across line breaks by hyphens
        t = HYPHEN_BREAK.matcher(t).replaceAll("$1$2");
        
        // Step 4: Collapse multiple spaces or tabs into a single space
        t = MULTI_SPACE.matcher(t).replaceAll(" ");
        
        // Step 5: Collapse multiple empty lines into at most one blank line (\n\n)
        t = MULTI_NEWLINE.matcher(t).replaceAll("\n\n");
        
        // Step 6: Trim trailing spaces on each individual line, preserving line layout
        StringBuilder sb = new StringBuilder(t.length());
        // split(..., -1) preserves trailing empty strings if the text ends in newlines
        for (String line : t.split("\n", -1)) {
            sb.append(line.stripTrailing()).append('\n');
        }
        
        // Return fully stripped text
        return sb.toString().strip();
    }
}

