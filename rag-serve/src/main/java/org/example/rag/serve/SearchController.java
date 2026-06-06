package org.example.rag.serve;

import io.micrometer.core.annotation.Timed;
import org.example.rag.model.Answer;
import org.example.rag.model.Citation;
import org.example.rag.model.RetrievedChunk;
import org.example.rag.pipeline.QueryPipeline;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.example.rag.serve.dto.*;

import java.util.List;
import java.util.Map;

/**
 * The read-only HTTP surface of the answering service. Three endpoints, exactly as agreed:
 * <ul>
 *   <li>{@code POST /search} — run retrieval (retrieve → freshness → rerank → dedup) and return the
 *       ranked chunks. No language model is called, so it is fast and cheap; useful for debugging
 *       retrieval and for clients that want to do their own thing with the sources.</li>
 *   <li>{@code POST /ask} — the full pipeline ending in a grounded, cited answer (non-streaming).</li>
 *   <li>{@code GET /healthz} — liveness/readiness for load balancers and orchestration.</li>
 * </ul>
 *
 * <p>The controller is intentionally thin: it converts request/response shapes and delegates all
 * logic to the core {@link QueryPipeline}. The {@code @Timed} annotations feed Micrometer so each
 * endpoints latency and call counts are exported to Prometheus at the metrics endpoint.
 *
 * <p>This service never writes anything — there is deliberately no ingest endpoint here.
 */
@RestController
public class SearchController {

    private final QueryPipeline pipeline;

    public SearchController(QueryPipeline pipeline) {
        this.pipeline = pipeline;
    }

    /** Retrieval only — ranked chunks, no generated answer. */
    @PostMapping("/search")
    @Timed(value = "rag.search", description = "Latency of the /search retrieval endpoint")
    public SearchResponse search(@RequestBody SearchRequest req) {
        Map<String, String> filter = req.filter();
        List<RetrievedChunk> hits = pipeline.retrieveOnly(req.query(), filter);
        return new SearchResponse(req.query(), hits.stream().map(SearchController::toHit).toList());
    }

    /** Full pipeline — grounded answer with citations (non-streaming). */
    @PostMapping("/ask")
    @Timed(value = "rag.ask", description = "Latency of the /ask full-pipeline endpoint")
    public AskResponse ask(@RequestBody SearchRequest req) {
        Answer answer = pipeline.ask(req.query(), req.filter());
        List<CitationDto> citations = answer.citations().stream()
                .map(c -> new CitationDto(c.marker(), c.title(), c.source())).toList();
        List<ChunkHit> context = answer.used().stream().map(SearchController::toHit).toList();
        return new AskResponse(req.query(), answer.text(), citations, context);
    }

    /** Liveness/readiness probe. Returns 200 with a small status payload. */
    @GetMapping("/healthz")
    public ResponseEntity<Map<String, String>> healthz() {
        return ResponseEntity.ok(Map.of("status", "ok"));
    }

    /** Flattens an internal retrieved chunk into the wire DTO. */
    private static ChunkHit toHit(RetrievedChunk rc) {
        var c = rc.chunk();
        return new ChunkHit(c.id(), c.title(), c.source(), rc.score(), c.text());
    }
}
