package org.example.rag.serve;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point for the read-only answering service — the always-on half of the system.
 *
 * <p>It exposes query endpoints ({@code /search}, {@code /ask}, {@code /healthz}) and a metrics
 * endpoint for Prometheus. It NEVER writes to the vector store or the state ledger; all indexing is
 * the batch jobs responsibility. Because it only reads, it can run with read-only database
 * credentials (least privilege).
 *
 * <p>Run with: {@code java -jar rag-serve.jar}, configured by the same environment variables the
 * batch job uses (see RagConfig). Spring Boot brings the HTTP server, connection handling, health,
 * and Micrometer/Prometheus metrics.
 */
@SpringBootApplication
public class RagServeApplication {
    public static void main(String[] args) {
        SpringApplication.run(RagServeApplication.class, args);
    }
}
