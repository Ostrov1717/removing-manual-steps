package com.rentaltracker.infrastracture;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;

public final class Database {

    private final String url;

    public Database(String filePath) {
        this.url = "jdbc:sqlite:" + Objects.requireNonNull(filePath, "DBFilePath");
    }

    public Connection openConnection() {
        try {
            Connection connection = DriverManager.getConnection(url);
            try (Statement st = connection.createStatement()) {
                st.execute("PRAGMA foreign_keys = ON");// In SQLite, foreign keys are disabled by default; enable them for each connection.
            } catch (SQLException e) {
                connection.close();
                throw e;
            }
            return connection;
        } catch (SQLException e) {
            throw new DatabaseUnavailableException("Cannot open database: " + url, e);
        }
    }

    // Creates tables if they don't already exist
    public void initSchema() {
        try (Connection connection = openConnection();
             Statement st = connection.createStatement()) {
            for (String ddl : Schema.STATEMENTS) {
                st.execute(ddl);
            }
        } catch (SQLException e) {
            throw new DatabaseUnavailableException("Cannot create schema in: " + url, e);
        }
    }

    // Performs the work within a single transaction
    public <T> T inTransaction(SqlWork<T> work) throws SQLException {
        try (Connection connection = openConnection()) {
            connection.setAutoCommit(false);
            try {
                T result = work.execute(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        }
    }
}
