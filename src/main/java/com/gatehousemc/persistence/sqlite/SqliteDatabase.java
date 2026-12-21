package com.gatehousemc.persistence.sqlite;

import com.gatehousemc.libs.PrivateLibraries;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.util.Properties;

public final class SqliteDatabase implements AutoCloseable {
    private static volatile Driver driver;
    private final Connection connection;

    public SqliteDatabase(Path path, int busyTimeoutMs) throws IOException, SQLException {
        Path absolute = path.toAbsolutePath().normalize();
        Path parent = absolute.getParent();
        if (parent != null) Files.createDirectories(parent);
        Connection opened = driver().connect("jdbc:sqlite:" + absolute, new Properties());
        if (opened == null) throw new SQLException("SQLite driver rejected the path " + absolute);
        try {
            MigrationRunner.initialize(opened, busyTimeoutMs);
        } catch (SQLException | RuntimeException error) {
            try {
                opened.close();
            } catch (SQLException closeError) {
                error.addSuppressed(closeError);
            }
            throw error;
        }
        connection = opened;
    }

    Connection connection() {
        return connection;
    }

    @Override
    public void close() throws SQLException {
        connection.close();
    }

    /**
     * Uses the bundled driver directly instead of going through {@link java.sql.DriverManager},
     * where another mod's SQLite driver could answer first.
     */
    private static synchronized Driver driver() throws IOException, SQLException {
        if (driver == null) {
            try {
                driver = (Driver) Class.forName("org.sqlite.JDBC", true, PrivateLibraries.loader())
                        .getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException | LinkageError error) {
                throw new SQLException("The bundled SQLite driver could not be loaded", error);
            }
        }
        return driver;
    }
}
