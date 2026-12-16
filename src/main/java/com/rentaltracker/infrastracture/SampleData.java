package com.rentaltracker.infrastracture;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

//Loading test data from the resource `db/sample-data.sql` (via the `--sample-data` startup flag and during tests).
public final class SampleData {

    static final String RESOURCE = "/db/sample-data.sql";

    private SampleData() {
    }

    public static void load(Database database) {
        List<String> statements = readStatements();
        try {
            database.inTransaction(connection -> {
                if (hasData(connection)) {
                    throw new SampleDataException(
                            "The database already contains items or rentals. "
                                    + "Delete the database file to load sample data again.");
                }
                try (Statement statement = connection.createStatement()) {
                    for (String sql : statements) {
                        statement.execute(sql);
                    }
                }
                return null;
            });
        } catch (SQLException e) {
            throw new SampleDataException("Cannot load sample data: " + e.getMessage(), e);
        }
    }

    private static boolean hasData(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             var rs = statement.executeQuery(
                     "SELECT (SELECT COUNT(*) FROM listed_items) + (SELECT COUNT(*) FROM rentals)")) {
            return rs.next() && rs.getLong(1) > 0;
        }
    }

    private static List<String> readStatements() {
        try (InputStream in = SampleData.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new SampleDataException("Sample data file not found: " + RESOURCE);
            }
            StringBuilder sql = new StringBuilder();
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                if (!line.trim().startsWith("--")) { // discard comment lines
                    sql.append(line).append('\n');
                }
            }
            List<String> result = new ArrayList<>();
            for (String part : sql.toString().split(";")) {
                if (!part.isBlank()) {
                    result.add(part.trim());
                }
            }
            return result;
        } catch (IOException e) {
            throw new SampleDataException("Cannot read sample data file", e);
        }
    }
}
