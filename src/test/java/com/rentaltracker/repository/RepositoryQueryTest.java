package com.rentaltracker.repository;

import com.rentaltracker.common.Page;
import com.rentaltracker.common.PageRequest;
import com.rentaltracker.domain.Item;
import com.rentaltracker.domain.ItemStatus;
import com.rentaltracker.domain.RentalDetails;
import com.rentaltracker.domain.User;
import com.rentaltracker.support.TestDb;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

// Repository methods that the services rely on, checked directly against sample-data.sql.
// (Only methods that production code actually calls are used here.)
class RepositoryQueryTest {

    @TempDir
    Path dir;

    private TestDb db;
    private UserRepository users;
    private ItemRepository items;
    private RentalRepository rentals;

    @BeforeEach
    void setUp() {
        db = new TestDb(dir);
        db.loadSampleData();
        users = new UserRepository(db.database());
        items = new ItemRepository(db.database());
        rentals = new RentalRepository(db.database());
    }

    // ---------- users ----------

    @Test
    void findFirst_isTheUserWithTheLowestId() {
        User first = users.findFirst().orElseThrow();

        assertEquals(1L, first.id());
        assertEquals("liisa", first.username());
        assertNotNull(first.createdAt());
    }

    @Test
    void findFirst_isEmptyInEmptyDatabase(@TempDir Path other) {
        UserRepository empty = new UserRepository(new TestDb(other).database());

        assertTrue(empty.findFirst().isEmpty());
    }

    @Test
    void findByUsername_withConnectionFindsExistingAndMissingUsers() throws SQLException {
        User siim = db.database().inTransaction(c -> users.findByUsername(c, "siim")).orElseThrow();
        boolean missing = db.database().inTransaction(c -> users.findByUsername(c, "nobody")).isPresent();

        assertEquals(4L, siim.id());
        assertFalse(missing);
    }

    @Test
    void create_withConnectionReturnsRowWithDatabaseTimestamp() throws SQLException {
        User created = db.database().inTransaction(c -> users.create(c, "zoya"));

        assertEquals(5L, created.id());
        assertEquals("zoya", created.username());
        assertNotNull(created.createdAt());
        assertEquals(5L, db.count("SELECT COUNT(*) FROM users"));
    }

    @Test
    void create_withConnectionRejectsDuplicateUsername() {
        assertThrows(SQLException.class, () -> db.database().inTransaction(c -> users.create(c, "liisa")));

        assertEquals(4L, db.count("SELECT COUNT(*) FROM users"));
    }

    // ---------- items ----------

    @Test
    void create_returnsItemWithGeneratedIdAndDatabaseTimestamp() {
        Item item = items.create(1, "Saw", "hand saw", new BigDecimal("7.25"), ItemStatus.AVAILABLE);

        assertEquals(15L, item.id());
        assertEquals(0, new BigDecimal("7.25").compareTo(item.costPerDay()));
        assertEquals(ItemStatus.AVAILABLE, item.status());
        assertNotNull(item.createdAt());
    }

    @Test
    void findById_mapsAllColumnsOrReturnsEmpty() {
        Item drill = items.findById(2).orElseThrow();

        assertEquals("Drill", drill.name());
        assertEquals("Cordless hammer drill", drill.description());
        assertEquals(0, new BigDecimal("4").compareTo(drill.costPerDay()));
        assertEquals(ItemStatus.RENTED, drill.status());
        assertEquals(1L, drill.ownerId());
        assertTrue(items.findById(999).isEmpty());
    }

    @Test
    void changeStatus_isConditionalOnTheExpectedCurrentStatus() throws SQLException {
        boolean first = db.database().inTransaction(
                c -> items.changeStatus(c, 1, ItemStatus.AVAILABLE, ItemStatus.UNLISTED));
        boolean repeated = db.database().inTransaction(
                c -> items.changeStatus(c, 1, ItemStatus.AVAILABLE, ItemStatus.UNLISTED));
        boolean unknown = db.database().inTransaction(
                c -> items.changeStatus(c, 999, ItemStatus.AVAILABLE, ItemStatus.UNLISTED));

        assertTrue(first);
        assertFalse(repeated);   // somebody else already changed it: nothing is updated
        assertFalse(unknown);
        assertEquals("unlisted", db.text("SELECT status FROM listed_items WHERE item_id = 1"));
    }

    @Test
    void findByOwner_pagesAreOrderedByIdAndCoverAllItems() {
        Page<Item> last = items.findByOwner(1, new PageRequest(3));

        assertEquals(4, last.content().size());
        assertEquals(14L, last.content().getLast().id());
        assertFalse(last.hasNext());
        assertTrue(items.findByOwner(1, new PageRequest(4)).isEmpty());
        assertTrue(items.findByOwner(2, new PageRequest(1)).isEmpty());
    }

    // ---------- rentals ----------

    @Test
    void hasActiveRental_isTrueOnlyForItemsWithAnActiveRental() throws SQLException {
        assertTrue(hasActiveRental(2));
        assertFalse(hasActiveRental(1));  // only a closed rental
        assertFalse(hasActiveRental(3));  // never rented
    }

    // A named method instead of a lambda inside assertTrue(...): JUnit's assertTrue has a BooleanSupplier overload,
    // and the compiler cannot infer the generic result type of inTransaction(...) there.
    private boolean hasActiveRental(long itemId) throws SQLException {
        return db.database().inTransaction(c -> rentals.hasActiveRental(c, itemId));
    }

    @Test
    void closeIfActive_closesOnceAndNeverTouchesHistory() throws SQLException {
        Instant when = Instant.parse("2026-06-16T11:30:00Z");

        boolean first = db.database().inTransaction(c -> rentals.closeIfActive(c, 1, when));
        boolean second = db.database().inTransaction(c -> rentals.closeIfActive(c, 1, when.plusSeconds(60)));
        boolean history = db.database().inTransaction(c -> rentals.closeIfActive(c, 7, when));

        assertTrue(first);
        assertFalse(second);
        assertFalse(history);
        assertEquals("2026-06-16 11:30", db.text("SELECT returned_at FROM rentals WHERE rental_id = 1"));
        assertEquals("2026-06-05 12:10", db.text("SELECT returned_at FROM rentals WHERE rental_id = 7"));
    }

    @Test
    void create_withConnectionStartsActiveRentalWithoutReturnTime() throws SQLException {
        Instant start = Instant.parse("2026-06-16T11:30:00Z");

        var rental = db.database().inTransaction(
                c -> rentals.create(c, 4, 2, start, start.plusSeconds(86_400)));

        assertEquals(8L, rental.id());
        assertEquals(start, rental.startTime());
        assertEquals(start.plusSeconds(86_400), rental.endTime());
        assertNull(rental.returnedAt());
        assertEquals("active", db.text("SELECT status FROM rentals WHERE rental_id = 8"));
    }

    @Test
    void findActiveByOwner_firstPageIsSortedByEndTime() {
        Page<RentalDetails> page = rentals.findActiveByOwner(1, new PageRequest(1));

        assertEquals(5, page.content().size());
        assertEquals(5L, page.content().getFirst().rentalId());   // ends 2026-06-17 08:00
        assertEquals(6L, page.content().getLast().rentalId());    // ends 2026-06-21 16:00
        assertTrue(page.hasNext());
    }

    @Test
    void findActiveByOwner_beyondTheLastPageAndForOtherOwnersIsEmpty() {
        assertTrue(rentals.findActiveByOwner(1, new PageRequest(3)).isEmpty());
        assertTrue(rentals.findActiveByOwner(2, new PageRequest(1)).isEmpty());
    }
}
