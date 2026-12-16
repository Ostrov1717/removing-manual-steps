package com.rentaltracker.infrastracture;

import com.rentaltracker.repository.Transactions;
import com.rentaltracker.repository.exception.DatabaseOpenException;
import com.rentaltracker.repository.exception.UniqueViolationException;
import com.rentaltracker.support.TestDb;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

// Connection, schema and transaction behaviour of the infrastructure layer plus its mapping in Transactions.
class DatabaseTest {

    @TempDir
    Path dir;

    private TestDb db;

    @BeforeEach
    void setUp() {
        db = new TestDb(dir);
    }

    private static void insertUser(java.sql.Connection connection, String name) throws SQLException {
        try (Statement st = connection.createStatement()) {
            st.executeUpdate("INSERT INTO users (username) VALUES ('" + name + "')");
        }
    }

    @Test
    void constructor_requiresAPath() {
        assertThrows(NullPointerException.class, () -> new Database(null));
    }

    @Test
    void initSchema_canBeRunAgainOnAnExistingDatabase() {
        db.execute("INSERT INTO users (username) VALUES ('anna')");

        db.database().initSchema();

        assertEquals(1L, db.count("SELECT COUNT(*) FROM users"));
        assertEquals(3L, db.count("SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' "
                + "AND name IN ('users', 'listed_items', 'rentals')"));
    }

    @Test
    void openConnection_enablesForeignKeys() throws SQLException {
        int enabled = db.database().inTransaction(connection -> {
            try (Statement st = connection.createStatement();
                 ResultSet rs = st.executeQuery("PRAGMA foreign_keys")) {
                return rs.next() ? rs.getInt(1) : -1;
            }
        });

        assertEquals(1, enabled);
    }

    @Test
    void createdAt_isFilledByTheDatabaseInAParsableFormat() {
        db.execute("INSERT INTO users (username) VALUES ('anna')");

        String createdAt = db.text("SELECT created_at FROM users WHERE username = 'anna'");

        assertTrue(createdAt.matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}(:\\d{2})?"), createdAt);
    }

    @Test
    void inTransaction_commitsOnSuccess() throws SQLException {
        String result = db.database().inTransaction(connection -> {
            insertUser(connection, "anna");
            return "done";
        });

        assertEquals("done", result);
        assertEquals(1L, db.count("SELECT COUNT(*) FROM users"));
    }

    @Test
    void inTransaction_rollsBackOnRuntimeException() {
        assertThrows(IllegalStateException.class, () -> db.database().inTransaction(connection -> {
            insertUser(connection, "anna");
            throw new IllegalStateException("boom");
        }));

        assertEquals(0L, db.count("SELECT COUNT(*) FROM users"));
    }

    @Test
    void inTransaction_rollsBackOnSqlException() {
        assertThrows(SQLException.class, () -> db.database().inTransaction(connection -> {
            insertUser(connection, "anna");
            insertUser(connection, "anna"); // UNIQUE violation
            return null;
        }));

        assertEquals(0L, db.count("SELECT COUNT(*) FROM users"));
    }

    @Test
    void transactions_translateSqlErrorsAndKeepTheDatabaseUnchanged() {
        Transactions transactions = new Transactions(db.database());

        assertThrows(UniqueViolationException.class, () -> transactions.run("Cannot add users", connection -> {
            insertUser(connection, "anna");
            insertUser(connection, "anna");
            return null;
        }));

        assertEquals(0L, db.count("SELECT COUNT(*) FROM users"));
    }

    @Test
    void transactions_returnTheResultOfTheWork() {
        Transactions transactions = new Transactions(db.database());

        long count = transactions.run("Cannot count users", connection -> {
            insertUser(connection, "anna");
            try (Statement st = connection.createStatement();
                 ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM users")) {
                rs.next();
                return rs.getLong(1);
            }
        });

        assertEquals(1L, count);
    }

    @Test
    void transactions_reportUnreachableDatabaseAsDatabaseOpenException() {
        Database unreachable = new Database(dir.resolve("no-such-dir").resolve("x.db").toString());

        assertThrows(DatabaseOpenException.class,
                () -> new Transactions(unreachable).run("Cannot do anything", connection -> null));
    }
}
