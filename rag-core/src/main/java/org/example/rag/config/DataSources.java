package org.example.rag.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import javax.sql.DataSource;

/**
 * Small factory for a pooled JDBC {@link DataSource} (HikariCP), used by the Postgres state ledger.
 * Kept in one place so connection-pool settings (sizes, timeouts) are tuned here rather than scattered.
 *
 * <p>For the read-only serving service, point this at a database user with read-only grants; the
 * batch job uses a user with write grants. Same code, different credentials — least privilege.
 */
public final class DataSources {

    private DataSources() {}

    public static DataSource hikari(String jdbcUrl, String user, String password) {
        HikariConfig hc = new HikariConfig();
        hc.setJdbcUrl(jdbcUrl);
        hc.setUsername(user);
        hc.setPassword(password);
        hc.setMaximumPoolSize(10);          // tune per service; 10 is a sane default for this workload
        hc.setMinimumIdle(2);
        hc.setConnectionTimeout(5_000);     // fail fast rather than hang if the DB is unreachable
        hc.setPoolName("rag-state-pool");
        return new HikariDataSource(hc);
    }
}
