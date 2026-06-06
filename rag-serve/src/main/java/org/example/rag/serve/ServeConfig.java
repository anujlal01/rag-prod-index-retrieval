package org.example.rag.serve;

import io.micrometer.core.instrument.MeterRegistry;
import org.example.rag.config.RagComponents;
import org.example.rag.config.RagConfig;
import org.example.rag.pipeline.QueryPipeline;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Bridges the systems shared {@link RagConfig} into Spring. It builds the core component stack once
 * at startup and publishes the read-only {@link QueryPipeline} as a Spring bean for the controller to
 * use. The components (store/DB connections) live for the lifetime of the service.
 *
 * <p>This is the single seam between the framework-free core library and the Spring world: everything
 * below it is plain Java, testable without Spring.
 */
@Configuration
public class ServeConfig {

    /**
     * Builds the component stack from environment configuration. Marked to close on shutdown so the
     * store and DB connection pool are released cleanly when the service stops.
     */
    @Bean(destroyMethod = "close")
    public RagComponents ragComponents() {
        return new RagComponents(RagConfig.fromEnv());
    }

    /** The read-side pipeline the controller calls for /search and /ask. */
    @Bean
    public QueryPipeline queryPipeline(RagComponents components) {
        return components.queryPipeline();
    }

    /** Exposes which retrieval mode is active so it can be reported on /healthz. */
    @Bean
    public RagConfig ragConfig(RagComponents components) {
        return components.config();
    }
}
