package org.example.rag.mcp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point for the MCP server runnable.
 *
 * <p>Spring Boot auto-configuration wires the Spring AI MCP server using the transport declared in
 * {@code application.yml} (stdio by default). On startup the server:
 * <ol>
 *   <li>Initialises {@link RagMcpConfig} — builds {@code RagComponents} from environment variables,
 *       exactly like the other two runnables.</li>
 *   <li>Discovers all {@code @Tool}-annotated methods in {@link RagTools} via the
 *       {@code ToolCallbackProvider} bean declared in {@link RagMcpConfig}.</li>
 *   <li>Responds to {@code list_tools} from any connecting MCP host with the four tools:
 *       {@code search}, {@code ingest_document}, {@code list_documents},
 *       {@code get_document_chunks}.</li>
 * </ol>
 *
 * <p>Run command (stdio transport):
 * <pre>
 *   java -jar rag-mcp-server/target/rag-mcp-server.jar
 * </pre>
 */
@SpringBootApplication
public class RagMcpServerApplication {

    public static void main(String[] args) {
        SpringApplication.run(RagMcpServerApplication.class, args);
    }
}
