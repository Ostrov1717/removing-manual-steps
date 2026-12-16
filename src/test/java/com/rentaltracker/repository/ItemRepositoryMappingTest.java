package com.rentaltracker.repository;

import com.rentaltracker.common.PageRequest;
import com.rentaltracker.repository.exception.MappingException;
import com.rentaltracker.repository.exception.RepositoryException;
import com.rentaltracker.support.TestDb;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

// A row of listed_items that cannot be turned into an Item must surface as MappingException
// from every query that reads items (closes the gap listed in docs/TEST_REPORT.md).
class ItemRepositoryMappingTest {

    @TempDir
    Path dir;

    private TestDb db;
    private ItemRepository items;
    private long ownerId;
    private long brokenItemId;

    @BeforeEach
    void setUp() {
        db = new TestDb(dir);
        items = new ItemRepository(db.database());
        db.execute("INSERT INTO users (username) VALUES ('anna')");
        ownerId = db.count("SELECT id FROM users WHERE username = 'anna'");
        db.execute("INSERT INTO listed_items (owner_id, item_name, description, cost_per_day, status, created_at) "
                + "VALUES (?, 'Drill', '', 100, 'available', 'garbage')", ownerId);
        brokenItemId = db.count("SELECT item_id FROM listed_items WHERE item_name = 'Drill'");
    }

    @Test
    void findById_withUnreadableTime_throwsMappingException() {
        RepositoryException e = assertThrows(RepositoryException.class, () -> items.findById(brokenItemId));

        assertEquals(MappingException.class, e.getClass());
    }

    @Test
    void findByOwner_withUnreadableTime_throwsMappingException() {
        RepositoryException e = assertThrows(RepositoryException.class,
                () -> items.findByOwner(ownerId, new PageRequest(1)));

        assertEquals(MappingException.class, e.getClass());
    }

    @Test
    void unreadableRow_isLeftUntouchedInDatabase() {
        assertThrows(RepositoryException.class, () -> items.findById(brokenItemId));

        assertEquals(1, db.count("SELECT COUNT(*) FROM listed_items WHERE created_at = 'garbage'"));
    }
}
