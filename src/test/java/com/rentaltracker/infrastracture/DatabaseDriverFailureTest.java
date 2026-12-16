package com.rentaltracker.infrastracture;

import com.rentaltracker.support.FakeJdbc;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// The catch blocks of Database that a real SQLite file cannot trigger: the connection opens, then a statement
// is rejected. In both cases the connection must be closed and the failure reported as DatabaseUnavailableException.
class DatabaseDriverFailureTest {

    private final Database database = new Database(FakeJdbc.PATH);

    @Test
    void openConnection_whenPragmaIsRejected_closesTheConnectionAndReportsUnavailable() throws SQLException {
        try (FakeJdbc fake = FakeJdbc.rejecting(sql -> sql.startsWith("PRAGMA"))) {

            DatabaseUnavailableException e = assertThrows(DatabaseUnavailableException.class, database::openConnection);

            assertEquals("Cannot open database: jdbc:sqlite:" + FakeJdbc.PATH, e.getMessage());
            assertInstanceOf(SQLException.class, e.getCause());
            assertTrue(e.getCause().getMessage().contains("PRAGMA foreign_keys"), e.getCause().getMessage());
            assertEquals(1, fake.openedConnections());
            assertEquals(1, fake.closedConnections(), "the half-opened connection must not leak");
        }
    }

    @Test
    void initSchema_whenADdlStatementIsRejected_closesTheConnectionAndReportsUnavailable() throws SQLException {
        try (FakeJdbc fake = FakeJdbc.rejecting(sql -> sql.startsWith("CREATE"))) {

            DatabaseUnavailableException e = assertThrows(DatabaseUnavailableException.class, database::initSchema);

            assertEquals("Cannot create schema in: jdbc:sqlite:" + FakeJdbc.PATH, e.getMessage());
            assertInstanceOf(SQLException.class, e.getCause());
            assertTrue(e.getCause().getMessage().contains("CREATE TABLE"), e.getCause().getMessage());
            assertEquals(1, fake.openedConnections());
            assertEquals(1, fake.closedConnections(), "the connection must be closed after a failed DDL");
        }
    }

    @Test
    void openConnection_whenNothingIsRejected_returnsAnOpenConnection() throws SQLException {
        try (FakeJdbc fake = FakeJdbc.rejecting(sql -> false);
             var connection = database.openConnection()) {

            assertEquals(1, fake.openedConnections());
            assertEquals(0, fake.closedConnections());
        }
    }
}
