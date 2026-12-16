package com.rentaltracker.support;



import com.rentaltracker.infrastracture.Database;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.*;

//  A real SQLite database in a temporary file (the directory is created and deleted by JUnit via @TempDir),
//  along with methods to verify its contents directly via SQL queries, bypassing the application code.
public final class TestDb {

    private final Database database;

    public TestDb(Path directory) {
        this.database = new Database(directory.resolve("test.db").toString());
        database.initSchema();
    }

    public Database database() {
        return database;
    }

    // Loads sample-data.sql from the test resources (a copy of the file from the assignment; prices are in cents).
    public void loadSampleData() {
        try (InputStream in = TestDb.class.getResourceAsStream("/db/sample-data.sql")) {
            if (in == null) {
                throw new IllegalStateException("sample-data.sql not found in test resources");
            }
            String script = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            StringBuilder sql = new StringBuilder();
            for (String line : script.split("\\R")) {
                if (!line.trim().startsWith("--")) { // discard comment lines
                    sql.append(line).append('\n');
                }
            }
            try (Connection connection = database.openConnection();
                 Statement statement = connection.createStatement()) {
                for (String part : sql.toString().split(";")) {
                    if (!part.isBlank()) {
                        statement.execute(part);
                    }
                }
            }
        } catch (IOException | SQLException e) {
            throw new IllegalStateException("Cannot load sample data", e);
        }
    }

    // Executes arbitrary SQL (prepares the test state).
    public void execute(String sql, Object... params) {
        try (Connection connection = database.openConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            bind(ps, params);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("Test SQL failed: " + sql, e);
        }
    }

    // The number from the first column of the first row, for example SELECT COUNT(*)
    public long count(String sql, Object... params) {
        String value = text(sql, params);
        return Long.parseLong(value);
    }

    // The value of the first column of the first row as text; null if there is no row or the value is NULL.
    public String text(String sql, Object... params) {
        try (Connection connection = database.openConnection();
             PreparedStatement ps = connection.prepareStatement(sql)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Test SQL failed: " + sql, e);
        }
    }

    private static void bind(PreparedStatement ps, Object[] params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            ps.setObject(i + 1, params[i]);
        }
    }
}
