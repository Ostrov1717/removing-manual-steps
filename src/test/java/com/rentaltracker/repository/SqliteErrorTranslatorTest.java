package com.rentaltracker.repository;

import com.rentaltracker.repository.exception.*;
import org.junit.jupiter.api.Test;
import org.sqlite.SQLiteErrorCode;
import org.sqlite.SQLiteException;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

// The failure kind is taken from the SQLite result code.
class SqliteErrorTranslatorTest {

    private static RepositoryException failureOf(String... statements) throws SQLException {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite::memory:");
             Statement st = c.createStatement()) {
            st.execute("PRAGMA foreign_keys = ON");
            st.execute("CREATE TABLE parent(id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE, v INTEGER CHECK (v > 0))");
            st.execute("CREATE TABLE child(id INTEGER PRIMARY KEY, pid INTEGER NOT NULL REFERENCES parent(id))");
            st.execute("CREATE UNIQUE INDEX ux_child_active ON child(pid) WHERE id < 100"); // a partial unique index
            st.execute("CREATE TRIGGER trg BEFORE INSERT ON child WHEN NEW.pid = 7 "
                    + "BEGIN SELECT RAISE(ABORT, 'any text at all'); END");
            st.execute("INSERT INTO parent(id, name, v) VALUES (1, 'a', 1)");
            st.execute("INSERT INTO parent(id, name, v) VALUES (7, 'b', 1)");
            for (int i = 0; i < statements.length; i++) {
                try {
                    st.execute(statements[i]);
                } catch (SQLException e) {
                    return SqliteErrorTranslator.translate("ctx", e);
                }
            }
        }
        throw new AssertionError("no SQLite error happened");
    }

    private static void assertKind(Class<?> expected, RepositoryException actual) {
        assertEquals(expected, actual.getClass(), actual.getMessage());
    }

    @Test
    void uniqueColumnIsUniqueViolation() throws SQLException {
        assertKind(UniqueViolationException.class, failureOf("INSERT INTO parent(name, v) VALUES ('a', 1)"));
    }

    @Test
    void primaryKeyIsUniqueViolation() throws SQLException {
        assertKind(UniqueViolationException.class, failureOf("INSERT INTO parent(id, name, v) VALUES (1, 'z', 1)"));
    }

    @Test
    void partialUniqueIndexIsUniqueViolation() throws SQLException {
        assertKind(UniqueViolationException.class,
                failureOf("INSERT INTO child(id, pid) VALUES (1, 1)", "INSERT INTO child(id, pid) VALUES (2, 1)"));
    }

    @Test
    void notNullIsNotNullViolation() throws SQLException {
        assertKind(NotNullViolationException.class, failureOf("INSERT INTO parent(name, v) VALUES (NULL, 1)"));
    }

    @Test
    void foreignKeyIsForeignKeyViolation() throws SQLException {
        assertKind(ForeignKeyViolationException.class, failureOf("INSERT INTO child(pid) VALUES (99)"));
    }

    @Test
    void checkConstraintIsCheckViolation() throws SQLException {
        assertKind(CheckViolationException.class, failureOf("INSERT INTO parent(name, v) VALUES ('q', 0)"));
    }

    @Test
    void triggerRaiseIsCheckViolationWhateverTheTriggerMessageSays() throws SQLException {
        // The message of the trigger ("any text at all") says nothing about a constraint: the code decides.
        assertKind(CheckViolationException.class, failureOf("INSERT INTO child(pid) VALUES (7)"));
    }

    @Test
    void syntaxErrorAndMissingTableAreGenericAccessErrors() throws SQLException {
        assertKind(DatabaseAccessException.class, failureOf("SELEC 1"));
        assertKind(DatabaseAccessException.class, failureOf("SELECT * FROM nope"));
    }

    @Test
    void contextAndOriginalExceptionAreKept() throws SQLException {
        RepositoryException e = failureOf("INSERT INTO parent(name, v) VALUES ('a', 1)");

        assertTrue(e.getMessage().startsWith("ctx: "), e.getMessage());
        assertTrue(e.getCause() instanceof SQLiteException);
    }

    @Test
    void impossibleToOpenTheFileIsAnOpenError() {
        SQLException e = null;
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:/no_such_directory_for_sure/x.db")) {
            // the driver opens the file at once
        } catch (SQLException ex) {
            e = ex;
        }
        assertTrue(e != null, "the driver must refuse to open the file");
        assertKind(DatabaseOpenException.class, SqliteErrorTranslator.translate("ctx", e));
    }

    // ---- the text of the message is NOT used ----

    @Test
    void codeDecidesEvenIfTheTextSaysSomethingElse() {
        // The text looks like a UNIQUE violation, the code says that the database is busy.
        SQLiteException busy = new SQLiteException("UNIQUE constraint failed: users.username",
                SQLiteErrorCode.SQLITE_BUSY);
        assertKind(DatabaseAccessException.class, SqliteErrorTranslator.translate("ctx", busy));

        // The text is meaningless, the code says UNIQUE.
        SQLiteException unique = new SQLiteException("???", SQLiteErrorCode.SQLITE_CONSTRAINT_UNIQUE);
        assertKind(UniqueViolationException.class, SqliteErrorTranslator.translate("ctx", unique));
    }

    @Test
    void extendedOpenCodesAreRecognizedByTheirPrimaryCode() {
        SQLiteException isDir = new SQLiteException("x", SQLiteErrorCode.SQLITE_CANTOPEN_ISDIR);
        SQLiteException notDb = new SQLiteException("x", SQLiteErrorCode.SQLITE_NOTADB);

        assertKind(DatabaseOpenException.class, SqliteErrorTranslator.translate("ctx", isDir));
        assertKind(DatabaseOpenException.class, SqliteErrorTranslator.translate("ctx", notDb));
    }

    @Test
    void anSqlExceptionWhichIsNotFromSqliteIsAGenericAccessError() {
        SQLException other = new SQLException("UNIQUE constraint failed: x", "23505", 19);

        assertKind(DatabaseAccessException.class, SqliteErrorTranslator.translate("ctx", other));
    }
}
