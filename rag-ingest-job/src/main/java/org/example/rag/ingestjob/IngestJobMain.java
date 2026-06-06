package org.example.rag.ingestjob;

import org.example.rag.chunk.ChunkerType;
import org.example.rag.config.RagComponents;
import org.example.rag.config.RagConfig;
import org.example.rag.ingest.IncrementalIngestionService;
import org.example.rag.ingest.WorklistReader;
import org.example.rag.model.IngestItem;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;

/**
 * The standalone batch ingestion job. This is one of the two runnables in the system (the other is
 * the read-only serving service). It is run on a schedule when the daily worklist of new/updated
 * documents is ready, does all the writing into the search store, and then exits.
 *
 * <p>Usage:
 * <pre>
 *   java -jar rag-ingest-job.jar --worklist /path/to/today.txt [--chunker SEMANTIC]
 * </pre>
 *
 * <p>The worklist is a plain text file, one locator per line, with an optional tab-separated tenant
 * column (see {@link WorklistReader}). Configuration (Qdrant, OpenAI, Postgres, batch size, etc.)
 * comes from environment variables via {@link RagConfig}, the same config the serving service uses.
 *
 * <p>Exit codes: {@code 0} if every document succeeded; {@code 1} if any document failed (the run
 * still processes the rest — failures are isolated — but a non-zero code lets a scheduler alert).
 */
@Command(name = "rag-ingest", mixinStandardHelpOptions = true, version = "rag-ingest 1.0",
        description = "Incrementally ingest a worklist of documents into the vector store.")
public class IngestJobMain implements Callable<Integer> {

    // The daily list of new/updated documents to process. Required.
    @Option(names = "--worklist", required = true,
            description = "Path to the worklist file (one locator per line, optional tab-separated tenant).")
    Path worklist;

    // Which chunking strategy to apply. Defaults to SEMANTIC (sentence/paragraph-aware splitting).
    @Option(names = "--chunker", defaultValue = "SEMANTIC",
            description = "Chunking strategy: ${COMPLETION-CANDIDATES}")
    ChunkerType chunker;

    @Override
    public Integer call() throws Exception {
        // 1) Load shared config from the environment (RAG_OFFLINE=true runs the network-free stack).
        RagConfig cfg = RagConfig.fromEnv();

        // 2) Assemble the live (or offline) component stack from that config.
        RagComponents components = new RagComponents(cfg);
        try {
            // 3) Read the worklist file into ingest items.
            List<IngestItem> items = WorklistReader.read(worklist);
            System.out.printf("Read %d item(s) from worklist %s [mode=%s, chunker=%s]%n",
                    items.size(), worklist, cfg.offline() ? "offline" : "live", chunker);

            // 4) Run incremental ingestion: skip unchanged, replace updated, insert new — in bounded
            //    batches, recording state only after durable writes (restartable, error-isolated).
            IncrementalIngestionService.Report r = components.ingestionService().ingestAll(items, chunker);

            // 5) Print a clear summary.
            System.out.printf("Done. total=%d new=%d updated=%d skipped=%d failed=%d%n",
                    r.total(), r.created(), r.updated(), r.skipped(), r.failed());
            if (!r.failures().isEmpty()) {
                System.err.println("Failures:");
                r.failures().forEach(f -> System.err.println("  - " + f));
            }
            // Non-zero exit if anything failed, so a scheduler (cron/Airflow) can alert.
            return r.failed() == 0 ? 0 : 1;
        } finally {
            // 6) Release store/DB connections on exit (this is a short-lived batch process).
            components.close();
        }
    }

    public static void main(String[] args) {
        int code = new CommandLine(new IngestJobMain()).execute(args);
        System.exit(code);
    }
}
