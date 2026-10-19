package dev.itemloom.paper.beam.data;

import java.io.PrintWriter;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.logging.Logger;

import javax.sql.DataSource;

/** A plain, pool-less SQLite {@link DataSource} over one file, for the table tests. */
public final class SqliteSource implements DataSource {

    private final String url;

    public SqliteSource(Path file) {
        this.url = "jdbc:sqlite:" + file;
    }

    /** {@code sqlite_master.sql} of {@code table}, as SQLite stores it. */
    public String ddl(String table) throws SQLException {
        try (Connection c = getConnection();
                Statement s = c.createStatement();
                ResultSet r =
                        s.executeQuery(
                                "SELECT sql FROM sqlite_master WHERE type = 'table' AND name = '"
                                        + table
                                        + "'")) {
            return r.next() ? r.getString(1) : null;
        }
    }

    public void execute(String sql) throws SQLException {
        try (Connection c = getConnection();
                Statement s = c.createStatement()) {
            s.executeUpdate(sql);
        }
    }

    @Override
    public Connection getConnection() throws SQLException {
        return DriverManager.getConnection(url);
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return getConnection();
    }

    @Override
    public PrintWriter getLogWriter() {
        return null;
    }

    @Override
    public void setLogWriter(PrintWriter out) {}

    @Override
    public void setLoginTimeout(int seconds) {}

    @Override
    public int getLoginTimeout() {
        return 0;
    }

    @Override
    public Logger getParentLogger() {
        return Logger.getGlobal();
    }

    @Override
    public <T> T unwrap(Class<T> type) throws SQLException {
        throw new SQLException("not a wrapper");
    }

    @Override
    public boolean isWrapperFor(Class<?> type) {
        return false;
    }
}
