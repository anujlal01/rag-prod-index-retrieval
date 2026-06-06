package org.example.rag.ingest;

import org.example.rag.model.IngestItem;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the daily worklist file handed to the ingestion job. The format is deliberately simple:
 * one locator per line (a file path or a web address), with an optional tab-separated second column
 * naming the tenant/owner the document belongs to (used later for access-control filtering).
 *
 * <pre>
 *   /data/docs/handbook.pdf
 *   https://en.wikipedia.org/wiki/RAG
 *   /data/docs/policy.md\tacme-corp
 * </pre>
 *
 * Blank lines and lines beginning with {@code #} (comments) are ignored. The reader does not decide
 * whether an item is new or updated — that is the ingestion service's job, via content hashing — it
 * only turns the file into a list of {@link IngestItem}s.
 *
 * <p>This is kept behind a single static method so the worklist <em>source</em> can be swapped later
 * (a queue, a database table) without touching the ingestion logic.
 */
public final class WorklistReader {

    private WorklistReader() {}

    /** Parses the worklist file at the given path into a list of ingest items. */
    public static List<IngestItem> read(Path file) throws IOException {
        List<IngestItem> items = new ArrayList<>();
        for (String raw : Files.readAllLines(file)) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue; // skip blanks and comments

            // Split on the first tab: [0] = locator, [1] = optional tenant.
            String[] parts = line.split("\t", 2);
            String locator = parts[0].strip();
            String tenant = parts.length > 1 ? parts[1].strip() : null;
            if (tenant != null && tenant.isEmpty()) tenant = null;

            items.add(new IngestItem(locator, tenant));
        }
        return items;
    }
}
