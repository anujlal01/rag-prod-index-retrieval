package org.example.rag.ingest.state;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe, non-persistent {@link IngestionStateStore} for tests and local development.
 * State is lost on process exit, so every run behaves like a first run — fine for testing the
 * decision logic, not for production incremental behaviour.
 */
public class InMemoryIngestionStateStore implements IngestionStateStore {

    private final Map<String, DocState> byKey = new ConcurrentHashMap<>();

    @Override public Optional<DocState> find(String docKey) { return Optional.ofNullable(byKey.get(docKey)); }
    @Override public void upsert(DocState state) { byKey.put(state.docKey(), state); }
    @Override public void delete(String docKey) { byKey.remove(docKey); }
    @Override public long count() { return byKey.size(); }
}
