package com.rentaltracker.repository;

import com.rentaltracker.common.PageRequest;
import com.rentaltracker.domain.ItemStatus;
import com.rentaltracker.repository.exception.DatabaseAccessException;
import com.rentaltracker.support.TestDb;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;

// Every repository method that opens its own connection translates SQLException into a typed exception.
// The database is opened normally, but its tables are gone, so each statement fails with "no such table".
// (Connection-taking methods let SQLException pass through: Transactions translates it, see DatabaseTest.)
class RepositoryDatabaseFailureTest {

    @TempDir
    Path dir;

    private UserRepository users;
    private ItemRepository items;
    private RentalRepository rentals;

    @BeforeEach
    void setUp() {
        TestDb db = new TestDb(dir);
        db.execute("DROP TABLE rentals");
        db.execute("DROP TABLE listed_items");
        db.execute("DROP TABLE users");
        users = new UserRepository(db.database());
        items = new ItemRepository(db.database());
        rentals = new RentalRepository(db.database());
    }

    private static void assertTranslated(String contextPrefix, Runnable action) {
        DatabaseAccessException e = assertThrows(DatabaseAccessException.class, action::run);

        assertTrue(e.getMessage().startsWith(contextPrefix), e.getMessage());
        assertInstanceOf(SQLException.class, e.getCause());
    }

    @Test
    void userRepository_findFirst() {
        assertTranslated("Cannot read the first user", () -> users.findFirst());
    }

    @Test
    void itemRepository_create() {
        assertTranslated("Cannot create item 'Drill'",
                () -> items.create(1, "Drill", "", BigDecimal.ONE, ItemStatus.AVAILABLE));
    }

    @Test
    void itemRepository_findById() {
        assertTranslated("Cannot read item 1", () -> items.findById(1));
    }

    @Test
    void itemRepository_findByOwner() {
        assertTranslated("Cannot read items of owner 1", () -> items.findByOwner(1, new PageRequest(1)));
    }

    @Test
    void rentalRepository_findActiveByOwner() {
        assertTranslated("Cannot read active rentals of owner 1",
                () -> rentals.findActiveByOwner(1, new PageRequest(1)));
    }
}
