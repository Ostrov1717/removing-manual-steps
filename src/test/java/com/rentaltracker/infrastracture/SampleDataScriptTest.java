package com.rentaltracker.infrastracture;

import com.rentaltracker.support.IsolatedSampleData;
import com.rentaltracker.support.TestDb;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// How SampleData treats the content of the script, using a replaced resource and a real database.
class SampleDataScriptTest {

    @TempDir
    Path dir;

    private TestDb db;

    @BeforeEach
    void setUp() {
        db = new TestDb(dir);
    }

    private static ByteArrayInputStream script(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void commentsAreSkippedAndEveryStatementIsExecuted() throws Throwable {
        IsolatedSampleData.load(db.database(), () -> script(
                "-- a comment line\n"
                        + "INSERT INTO users (username) VALUES ('a');\n"
                        + "-- another comment\n"
                        + "INSERT INTO users (username) VALUES ('b');\n"));

        assertEquals(2L, db.count("SELECT COUNT(*) FROM users"));
    }

    @Test
    void failingStatement_isReportedAndNothingIsLoaded() {
        SampleDataException e = assertThrows(SampleDataException.class, () -> IsolatedSampleData.load(
                db.database(), () -> script(
                        "INSERT INTO users (username) VALUES ('a');\n"
                                + "INSERT INTO no_such_table VALUES (1);\n")));

        assertTrue(e.getMessage().startsWith("Cannot load sample data: "), e.getMessage());
        assertInstanceOf(SQLException.class, e.getCause());
        assertEquals(0L, db.count("SELECT COUNT(*) FROM users"), "the first statement must be rolled back");
    }
}
