package org.example.rag.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.rag.config.RagComponents;
import org.example.rag.config.RagConfig;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring configuration for the MCP server.
 *
 * <p>Responsibilities:
 * <ol>
 *   <li>Build {@link RagComponents} from environment variables — the same factory used by
 *       {@code rag-ingest-job} and {@code rag-serve}, so all three runnables share one
 *       configuration source of truth.</li>
 *   <li>Construct {@link RagTools}, injecting the components it needs.</li>
 *   <li>Register all {@code @Tool}-annotated methods in {@code RagTools} as MCP tools via a
 *       {@link ToolCallbackProvider} bean. Spring AI's MCP auto-configuration picks this bean up
 *       and includes the tools in every {@code list_tools} response.</li>
 * </ol>
 *
 * <p>No changes to {@code rag-core} are required: this class wires the existing services from the
 * outside, exactly as the other two runnables do.
 */
@Configuration
public class RagMcpConfig {

    /**
     * Allowed base directory for the {@code ingest_document} tool. Injected from
     * {@code application.yml} (key: {@code rag.mcp.ingest-allowed-dir}), overridable via the
     * {@code RAG_INGEST_ALLOWED_DIR} environment variable.
     *
     * <p>This value is the server-side secondary path check. The host layer must also validate paths
     * before forwarding tool calls to the server (primary check).
     */
    @Value("${rag.mcp.ingest-allowed-dir:data}")
    private String ingestAllowedDir;

    /**
     * Builds {@link RagComponents} from environment variables.
     *
     * <p>This is the composition root shared across all runnables. {@code RagComponents} holds the
     * embedder, vector store, and state store as singletons — Spring manages their lifecycle and
     * calls {@code close()} via the destroy method when the application shuts down.
     */
    @Bean(destroyMethod = "close")
    public RagComponents ragComponents() {
        RagConfig config = RagConfig.fromEnv();
        return new RagComponents(config);
    }

    /**
     * Shared Jackson {@link ObjectMapper} for serialising tool results (chunk lists, doc state lists)
     * to JSON strings returned to the model.
     */
    @Bean
    public ObjectMapper objectMapper() {
        return new ObjectMapper();
    }

    /**
     * The tool implementation bean. Receives the shared components and the allowed-ingest-dir config.
     */
    @Bean
    public RagTools ragTools(RagComponents ragComponents, ObjectMapper objectMapper) {
        return new RagTools(ragComponents, objectMapper, ingestAllowedDir);
    }

    /**
     * Registers all {@code @Tool}-annotated methods in {@link RagTools} with the Spring AI MCP
     * server. This is what causes the four tools ({@code search}, {@code ingest_document},
     * {@code list_documents}, {@code get_document_chunks}) to appear in every {@code list_tools}
     * response the server sends to connecting MCP hosts.
     *
     * <p>Spring AI's MCP auto-configuration detects this bean and includes it in the MCP server
     * setup — no manual registration required.
     */
    @Bean
    public ToolCallbackProvider ragToolCallbacks(RagTools ragTools) {
        // MethodToolCallbackProvider scans the given bean for @Tool-annotated methods,
        // reads their @ToolParam descriptions to build MCP-compatible input schemas,
        // and wraps each method as a callable MCP tool.
        return MethodToolCallbackProvider.builder()
                .toolObjects(ragTools)
                .build();
    }
}
