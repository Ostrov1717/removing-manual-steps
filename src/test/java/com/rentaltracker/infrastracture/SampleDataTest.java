package com.rentaltracker.infrastracture;

import com.rentaltracker.support.TestDb;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Loading sample-data.sql: all or nothing; it cannot be loaded a second time.
class SampleDataTest {

    @TempDir
    Path dir;

    private TestDb db;

    @BeforeEach
    void setUp() {
        db = new TestDb(dir);
    }

    @Test
    void load_fillsAllTables() {
        SampleData.load(db.database());

        assertEquals(4L, db.count("SELECT COUNT(*) FROM users"));
        assertEquals(14L, db.count("SELECT COUNT(*) FROM listed_items"));
        assertEquals(7L, db.count("SELECT COUNT(*) FROM rentals"));
        assertEquals(6L, db.count("SELECT COUNT(*) FROM listed_items WHERE status = 'available'"));
        assertEquals(6L, db.count("SELECT COUNT(*) FROM listed_items WHERE status = 'rented'"));
        assertEquals(2L, db.count("SELECT COUNT(*) FROM listed_items WHERE status = 'unlisted'"));
    }

    @Test
    void secondLoad_isRefusedAndChangesNothing() {
        SampleData.load(db.database());

        SampleDataException e = assertThrows(SampleDataException.class, () -> SampleData.load(db.database()));

        assertTrue(e.getMessage().contains("already contains"), e.getMessage());

        assertEquals(14L, db.count("SELECT COUNT(*) FROM listed_items"));
        assertEquals(7L, db.count("SELECT COUNT(*) FROM rentals"));
    }

    @Test
    void load_keepsAlreadyRegisteredOwnerAndAttachesItemsToHim() {
        db.execute("INSERT INTO users (id, username) VALUES (1, 'anna')"); // The owner was created via the app.

        SampleData.load(db.database());

        assertEquals("anna", db.text("SELECT username FROM users WHERE id = 1")); // OR IGNORE: row saved
        assertEquals(4L, db.count("SELECT COUNT(*) FROM users"));
        assertEquals(14L, db.count("SELECT COUNT(*) FROM listed_items WHERE owner_id = 1"));
    }
}
