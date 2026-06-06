package org.example.rag.ingest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.rag.model.RagDocument;
import org.example.rag.model.SourceType;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Fetches the plain-text extract of a Wikipedia article by title or full URL,
 * using the MediaWiki REST API (no API key needed).
 * Extracted revision codes (`lastrevid`) are mapped to the document version.
 */
public class WikipediaParser implements Parser {

    // Jackson ObjectMapper to parse the MediaWiki JSON response payload
    private static final ObjectMapper MAPPER = new ObjectMapper();
    
    // Standard HTTP client to perform GET queries against en.wikipedia.org
    private final HttpClient http = HttpClient.newHttpClient();

    @Override
    public RagDocument parse(String locator) throws Exception {
        // Resolve URL path or raw string into clean Wikipedia article title
        String title = toTitle(locator);
        String encoded = URLEncoder.encode(title, StandardCharsets.UTF_8);
        
        // Formulate request URL. parameters explained:
        // - action=query: Queries MediaWiki API
        // - prop=extracts|info: Retrieves plain text extracts and page metadata
        // - explaintext=1: Requests clean text extracts instead of raw HTML markup
        // - format=json: Output payload format
        // - redirects=1: Automatically resolves redirect aliases to primary page title
        // - titles: The URL encoded title target
        String url = "https://en.wikipedia.org/w/api.php?action=query&prop=extracts|info"
                + "&explaintext=1&format=json&redirects=1&titles=" + encoded;

        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", "rag-java/0.1 (educational)")
                .GET().build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) {
            throw new IllegalStateException("Wikipedia API returned HTTP " + resp.statusCode());
        }

        // Parse JSON response. Response nesting is: query -> pages -> {pageId}
        JsonNode pages = MAPPER.readTree(resp.body()).path("query").path("pages");
        JsonNode page = pages.elements().hasNext() ? pages.elements().next() : null;
        if (page == null || page.has("missing")) {
            throw new IllegalArgumentException("Wikipedia article not found: " + title);
        }
        
        // Extract resolved title, extract text content, and versioning info
        String resolvedTitle = page.path("title").asText(title);
        String text = page.path("extract").asText("");
        
        // Extracting revision ID to act as a monotonic version key for version registry checking
        String version = page.path("lastrevid").asText("");
        
        // Formulate canonical URL path to the wiki page
        String pageUrl = "https://en.wikipedia.org/wiki/"
                + URLEncoder.encode(resolvedTitle.replace(' ', '_'), StandardCharsets.UTF_8);
        String id = "wiki:" + resolvedTitle;
        
        // Build document package with metadata tags for tracking
        return new RagDocument(id, resolvedTitle, pageUrl, SourceType.WIKIPEDIA, text,
                Map.of("source_type", "wikipedia", "doc_key", id, "version", version));
    }

    /**
     * Converts a locator locator (e.g. "https://en.wikipedia.org/wiki/RAG")
     * into a clean article title ("RAG") by extracting the path segment and
     * decoding URL characters.
     *
     * @param locator Article title or full Wikipedia page URL.
     * @return Decoded plain-text article title.
     */
    private String toTitle(String locator) {
        if (locator.startsWith("http")) {
            // Find "/wiki/" segment and cut off previous segments
            String tail = locator.substring(locator.lastIndexOf("/wiki/") + "/wiki/".length());
            // URL decode and replace underscores back with space characters
            return URLDecoder.decode(tail, StandardCharsets.UTF_8).replace('_', ' ');
        }
        return locator;
    }
}

