package com.rentaltracker.repository;

import com.rentaltracker.common.PageRequest;
import com.rentaltracker.domain.ItemStatus;
import com.rentaltracker.infrastracture.Database;
import com.rentaltracker.infrastracture.DatabaseUnavailableException;
import com.rentaltracker.repository.exception.*;
import com.rentaltracker.support.TestDb;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

//"Constraints layer": each violation triggers its own specific exception,
// and nothing is left behind in the database.
class RepositoryConstraintTest {

    private static final Instant NOW = Instant.parse("2026-06-16T11:30:00Z");

    @TempDir
    Path dir;

    private TestDb db;
    private UserRepository users;
    private ItemRepository items;
    private RentalRepository rentals;
    private Transactions transactions;

    @BeforeEach
    void setUp() {
        db = new TestDb(dir);
        users = new UserRepository(db.database());
        items = new ItemRepository(db.database());
        rentals = new RentalRepository(db.database());
        transactions = new Transactions(db.database());
    }

    // ---------- helpers: only repository methods that production code uses ----------

    // Users are inserted with plain SQL; the id is read back.
    private long addUser(String name) {
        db.execute("INSERT INTO users (username) VALUES (?)", name);
        return db.count("SELECT id FROM users WHERE username = ?", name);
    }

    private long addItem(long ownerId) {
        return items.create(ownerId, "Drill", "", BigDecimal.ONE, ItemStatus.AVAILABLE).id();
    }

    // Goes through Transactions, exactly like RentalService: SQLite errors arrive as typed exceptions.
    private void addRental(long itemId, long renterId, Instant start, Instant end) {
        transactions.run("Cannot create rental", c -> rentals.create(c, itemId, renterId, start, end));
    }

    private static void assertExactly(Class<? extends RepositoryException> expected, RepositoryException actual) {
        assertEquals(expected, actual.getClass());
    }

    // ---------- UNIQUE ----------

    @Test
    void duplicateUsername_throwsUniqueViolation() {
        addUser("anna");

        RepositoryException e = assertThrows(RepositoryException.class,
                () -> transactions.run("Cannot create user", c -> users.create(c, "anna")));

        assertExactly(UniqueViolationException.class, e);
        assertEquals(1L, db.count("SELECT COUNT(*) FROM users"));
    }

    // ---------- FOREIGN KEY ----------

    @Test
    void rentalForMissingItem_throwsForeignKeyViolation() {
        long renterId = addUser("boris");

        RepositoryException e = assertThrows(RepositoryException.class,
                () -> addRental(999, renterId, NOW, NOW));

        assertExactly(ForeignKeyViolationException.class, e);
        assertEquals(0L, db.count("SELECT COUNT(*) FROM rentals"));
    }

    @Test
    void rentalForMissingRenter_throwsForeignKeyViolation() {
        long itemId = addItem(addUser("anna"));

        RepositoryException e = assertThrows(RepositoryException.class,
                () -> addRental(itemId, 999, NOW, NOW));

        assertExactly(ForeignKeyViolationException.class, e);
        assertEquals(0L, db.count("SELECT COUNT(*) FROM rentals"));
    }

    @Test
    void itemForMissingOwner_throwsForeignKeyViolation() {
        RepositoryException e = assertThrows(RepositoryException.class,
                () -> items.create(999, "Drill", "", BigDecimal.ONE, ItemStatus.AVAILABLE));

        assertExactly(ForeignKeyViolationException.class, e);
        assertEquals(0L, db.count("SELECT COUNT(*) FROM listed_items"));
    }

    // ---------- NOT NULL ----------

    @Test
    void itemWithoutName_throwsNotNullViolation() {
        long ownerId = addUser("anna");

        RepositoryException e = assertThrows(RepositoryException.class,
                () -> items.create(ownerId, null, "no name", BigDecimal.ONE, ItemStatus.AVAILABLE));

        assertExactly(NotNullViolationException.class, e);
        assertEquals(0L, db.count("SELECT COUNT(*) FROM listed_items"));
    }

    @Test
    void itemWithoutDescription_throwsNotNullViolation() {
        long ownerId = addUser("anna");

        RepositoryException e = assertThrows(RepositoryException.class,
                () -> items.create(ownerId, "Drill", null, BigDecimal.ONE, ItemStatus.AVAILABLE));

        assertExactly(NotNullViolationException.class, e);
        assertEquals(0L, db.count("SELECT COUNT(*) FROM listed_items"));
    }

    // ---------- CHECK ----------
    // The repository only accepts enums, so we write an invalid status using raw SQL
    // and verify that the SQLite error is correctly converted into a CheckViolationException.

    @Test
    void itemWithUnknownStatus_isTranslatedToCheckViolation() {
        long ownerId = addUser("anna");

        RepositoryException e = failureOf("INSERT INTO listed_items "
                + "(owner_id, item_name, description, cost_per_day, status) "
                + "VALUES (" + ownerId + ", 'x', 'x', 100, 'broken')");

        assertExactly(CheckViolationException.class, e);
        assertEquals(0L, db.count("SELECT COUNT(*) FROM listed_items"));
    }

    @Test
    void rentalWithUnknownStatus_isTranslatedToCheckViolation() {
        long itemId = addItem(addUser("anna"));
        long renterId = addUser("boris");

        RepositoryException e = failureOf("INSERT INTO rentals "
                + "(item_id, renter_id, start_time, end_time, status) "
                + "VALUES (" + itemId + ", " + renterId + ", '2026-06-16 11:30', '2026-06-17 11:30', 'lost')");

        assertExactly(CheckViolationException.class, e);
        assertEquals(0L, db.count("SELECT COUNT(*) FROM rentals"));
    }

    @Test
    void updatingItemToUnknownStatus_isTranslatedToCheckViolationAndKeepsOldValue() {
        long itemId = addItem(addUser("anna"));

        RepositoryException e = failureOf("UPDATE listed_items SET status = 'broken' WHERE item_id = " + itemId);

        assertExactly(CheckViolationException.class, e);
        assertEquals("available", db.text("SELECT status FROM listed_items WHERE item_id = ?", itemId));
    }

    // ---------- one active rental per item (partial unique index) ----------

    @Test
    void secondActiveRentalForSameItem_throwsUniqueViolation() {
        db.loadSampleData(); // item 2 already rented by 1

        RepositoryException e = assertThrows(RepositoryException.class,
                () -> addRental(2, 3, NOW, NOW.plusSeconds(86_400)));

        assertExactly(UniqueViolationException.class, e);
        assertEquals(1L, db.count("SELECT COUNT(*) FROM rentals WHERE item_id = 2 AND status = 'active'"));
    }

    @Test
    void newActiveRentalAfterClosedOne_isAllowed() {
        db.loadSampleData(); // item 1 has only closed rental status 7

        addRental(1, 2, NOW, NOW.plusSeconds(86_400));

        assertEquals(1L, db.count("SELECT COUNT(*) FROM rentals WHERE item_id = 1 AND status = 'active'"));
        assertEquals(2L, db.count("SELECT COUNT(*) FROM rentals WHERE item_id = 1"));
    }


    // ---------- the database didn't open ----------

    @Test
    void repositoryOnUnreachablePath_throwsDatabaseOpenException() {
        Database unreachable = new Database(dir.resolve("no-such-dir").resolve("x.db").toString());

        RepositoryException e = assertThrows(RepositoryException.class,
                () -> new UserRepository(unreachable).findFirst());

        assertExactly(DatabaseOpenException.class, e);
    }

    @Test
    void everyRepositoryReportsUnreachableDatabaseTheSameWay() {
        Database unreachable = new Database(dir.resolve("no-such-dir").resolve("x.db").toString());

        assertThrows(DatabaseOpenException.class, () -> new UserRepository(unreachable).findFirst());
        assertThrows(DatabaseOpenException.class, () -> new ItemRepository(unreachable).findById(1));
        assertThrows(DatabaseOpenException.class, () -> new RentalRepository(unreachable).findActiveByOwner(1, new PageRequest(1)));
    }

    @Test
    void initSchemaOnUnreachablePath_throwsDatabaseUnavailable() {
        Database unreachable = new Database(dir.resolve("no-such-dir").resolve("x.db").toString());

        assertThrows(DatabaseUnavailableException.class, unreachable::initSchema);
    }

    // ---------- mapping errors ----------

    @Test
    void unreadableTimeInUsersRow_throwsMappingException() {
        db.execute("INSERT INTO users (username, created_at) VALUES ('broken', 'garbage')");

        RepositoryException e = assertThrows(RepositoryException.class, () -> users.findFirst());

        assertExactly(MappingException.class, e);
    }

    @Test
    void unreadableTimeInRentalsRow_throwsMappingException() {
        long ownerId = addUser("anna");
        long renterId = addUser("boris");
        long itemId = addItem(ownerId);
        db.execute("INSERT INTO rentals (rental_id, item_id, renter_id, start_time, end_time, status) "
                + "VALUES (1, ?, ?, 'yesterday', '2026-06-17 11:30', 'active')", itemId, renterId);

        RepositoryException e = assertThrows(RepositoryException.class,
                () -> rentals.findActiveByOwner(ownerId, new PageRequest(1)));

        assertExactly(MappingException.class, e);
    }

    // Executes "bad" SQL and returns whatever the translator converts into
    private RepositoryException failureOf(String sql) {
        try (Connection connection = db.database().openConnection();
             Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        } catch (SQLException e) {
            return SqliteErrorTranslator.translate("Test statement failed", e);
        }
        throw new AssertionError("The statement was expected to fail: " + sql);
    }
}
