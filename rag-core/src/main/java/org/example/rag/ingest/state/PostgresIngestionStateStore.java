package org.example.rag.ingest.state;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

/**
 * Production {@link IngestionStateStore} backed by PostgreSQL via a pooled {@link DataSource}
 * (e.g. HikariCP). Chosen over storing this state inside the vector DB because the ledger wants
 * transactional upserts and ad-hoc queryability (audits, "what changed", reconciliation), which a
 * relational store gives cleanly and which most production stacks already operate.
 *
 * <p>The table is created on construction if absent. The {@code upsert} uses Postgres
 * {@code INSERT ... ON CONFLICT DO UPDATE} so it is atomic and idempotent under retries.
 *
 * <pre>
 *   CREATE TABLE rag_doc_state (
 *     doc_key      TEXT PRIMARY KEY,
 *     content_hash TEXT NOT NULL,
 *     version      TEXT,
 *     chunk_count  INT  NOT NULL,
 *     updated_at   TIMESTAMPTZ NOT NULL DEFAULT now()
 *   );
 * </pre>
 */
public class PostgresIngestionStateStore implements IngestionStateStore {

    private final DataSource dataSource;

    public PostgresIngestionStateStore(DataSource dataSource) {
        this.dataSource = dataSource;
        initSchema();
    }

    /** Creates the state table if it does not already exist. Safe to call repeatedly. */
    private void initSchema() {
        String ddl = """
            CREATE TABLE IF NOT EXISTS rag_doc_state (
              doc_key      TEXT PRIMARY KEY,
              content_hash TEXT NOT NULL,
              version      TEXT,
              chunk_count  INT  NOT NULL,
              updated_at   TIMESTAMPTZ NOT NULL DEFAULT now()
            )""";
        try (Connection c = dataSource.getConnection(); PreparedStatement ps = c.prepareStatement(ddl)) {
            ps.execute();
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to initialize rag_doc_state schema", e);
        }
    }

    @Override
    public Optional<DocState> find(String docKey) {
        String sql = "SELECT doc_key, content_hash, version, chunk_count FROM rag_doc_state WHERE doc_key = ?";
        try (Connection c = dataSource.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, docKey);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                return Optional.of(new DocState(
                        rs.getString("doc_key"),
                        rs.getString("content_hash"),
                        rs.getString("version"),
                        rs.getInt("chunk_count")));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("find(" + docKey + ") failed", e);
        }
    }

    @Override
    public void upsert(DocState s) {
        // Atomic insert-or-update; updated_at is refreshed so the ledger doubles as an audit trail.
        String sql = """
            INSERT INTO rag_doc_state (doc_key, content_hash, version, chunk_count, updated_at)
            VALUES (?, ?, ?, ?, now())
            ON CONFLICT (doc_key) DO UPDATE SET
              content_hash = EXCLUDED.content_hash,
              version      = EXCLUDED.version,
              chunk_count  = EXCLUDED.chunk_count,
              updated_at   = now()""";
        try (Connection c = dataSource.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, s.docKey());
            ps.setString(2, s.contentHash());
            ps.setString(3, s.version());
            ps.setInt(4, s.chunkCount());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("upsert(" + s.docKey() + ") failed", e);
        }
    }

    @Override
    public void delete(String docKey) {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM rag_doc_state WHERE doc_key = ?")) {
            ps.setString(1, docKey);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("delete(" + docKey + ") failed", e);
        }
    }

    @Override
    public long count() {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT count(*) FROM rag_doc_state");
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0L;
        } catch (SQLException e) {
            throw new IllegalStateException("count() failed", e);
        }
    }
}
