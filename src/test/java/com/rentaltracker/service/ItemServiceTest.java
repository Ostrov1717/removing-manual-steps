package com.rentaltracker.service;

import com.rentaltracker.common.Page;
import com.rentaltracker.common.PageRequest;
import com.rentaltracker.domain.Item;
import com.rentaltracker.domain.ItemStatus;
import com.rentaltracker.domain.NewItem;
import com.rentaltracker.domain.User;
import com.rentaltracker.logging.EventLog;
import com.rentaltracker.repository.ItemRepository;
import com.rentaltracker.repository.RentalRepository;
import com.rentaltracker.repository.Transactions;
import com.rentaltracker.repository.UserRepository;
import com.rentaltracker.support.TestDb;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

// ItemService on a real database filled with sample-data.sql: owner liisa (id 1) has 14 items
// (available: 1, 4, 5, 7, 8, 9; rented: 2, 6, 10, 11, 12, 13; unlisted: 3, 14).
class ItemServiceTest {

    @TempDir
    Path dir;

    private TestDb db;
    private ItemService service;
    private User owner;
    private User stranger;

    @BeforeEach
    void setUp() {
        db = new TestDb(dir);
        db.loadSampleData();
        Transactions transactions = new Transactions(db.database());
        service = new ItemService(transactions, new ItemRepository(db.database()),
                new RentalRepository(db.database()), new ItemValidator(), EventLog.NOOP);
        owner = new UserRepository(db.database()).findFirst().orElseThrow();
        stranger = new User(2, "meelis", Instant.EPOCH);
    }

    private String status(long itemId) {
        return db.text("SELECT status FROM listed_items WHERE item_id = ?", itemId);
    }

    private static List<String> names(Page<Item> page) {
        return page.content().stream().map(Item::name).toList();
    }

    // ---------- listItem ----------

    @Test
    void listItem_createsAvailableItemWithTrimmedValues() {
        Item item = service.listItem(owner, new NewItem("  Saw ", " hand saw ", new BigDecimal("12.5")));

        assertEquals("Saw", item.name());
        assertEquals("hand saw", item.description());
        assertEquals(0, new BigDecimal("12.50").compareTo(item.costPerDay()));
        assertEquals(ItemStatus.AVAILABLE, item.status());
        assertEquals(owner.id(), item.ownerId());
        assertNotNull(item.createdAt());
        assertEquals(15L, db.count("SELECT COUNT(*) FROM listed_items"));
    }

    @Test
    void listItem_emptyDescriptionIsAllowed() {
        Item item = service.listItem(owner, new NewItem("Saw", "", BigDecimal.ONE));

        assertEquals("", item.description());
    }

    @Test
    void listItem_invalidInputSavesNothing() {
        assertThrows(ValidationException.class, () -> service.listItem(owner, new NewItem("  ", "d", BigDecimal.ONE)));
        assertThrows(ValidationException.class, () -> service.listItem(owner, new NewItem("Saw", "d", new BigDecimal("-1"))));
        assertThrows(ValidationException.class, () -> service.listItem(owner, new NewItem("Saw", "d", new BigDecimal("1.234"))));
        assertThrows(ValidationException.class, () -> service.listItem(owner, new NewItem("Saw", "d", null)));

        assertEquals(14L, db.count("SELECT COUNT(*) FROM listed_items"));
    }

    // ---------- delist / relist ----------

    @Test
    void delist_availableItemBecomesUnlisted() {
        Item changed = service.delist(owner, 1);

        assertEquals(ItemStatus.UNLISTED, changed.status());
        assertEquals("unlisted", status(1));
    }

    @Test
    void delist_rentedItemBecomesUnlistedAndRentalStaysActive() {
        service.delist(owner, 2);

        assertEquals("unlisted", status(2));
        assertEquals(1L, db.count("SELECT COUNT(*) FROM rentals WHERE item_id = 2 AND status = 'active'"));
    }

    @Test
    void delist_alreadyUnlistedItemIsRefused() {
        assertThrows(InvalidStateTransitionException.class, () -> service.delist(owner, 3));

        assertEquals("unlisted", status(3));
    }

    @Test
    void relist_unlistedItemBecomesAvailable() {
        Item changed = service.relist(owner, 3);

        assertEquals(ItemStatus.AVAILABLE, changed.status());
        assertEquals("available", status(3));
    }

    @Test
    void relist_availableItemIsRefused() {
        assertThrows(InvalidStateTransitionException.class, () -> service.relist(owner, 1));
    }

    @Test
    void relist_isRefusedWhileTheItemIsStillOutOnRent() {
        service.delist(owner, 2); // delisted while rented: the rental is still active

        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> service.relist(owner, 2));

        assertTrue(e.getMessage().contains("still rented"), e.getMessage());
        assertEquals(BusinessRuleException.STILL_RENTED, e.reason());
        assertEquals("unlisted", status(2));
    }

    @Test
    void foreignOrMissingItem_isRefusedAndNothingChanges() {
        BusinessRuleException foreign = assertThrows(BusinessRuleException.class, () -> service.delist(stranger, 1));
        BusinessRuleException missing = assertThrows(BusinessRuleException.class, () -> service.delist(owner, 999));

        assertTrue(foreign.getMessage().contains("not one of your items"), foreign.getMessage());
        assertTrue(missing.getMessage().contains("not one of your items"), missing.getMessage());
        assertEquals(BusinessRuleException.NOT_YOUR_ITEM, foreign.reason());
        assertEquals(BusinessRuleException.NOT_YOUR_ITEM, missing.reason());
        assertEquals("available", status(1));
    }

    // ---------- reading ----------

    @Test
    void findByOwner_splitsFourteenItemsIntoPagesOfFiveFiveFour() {
        Page<Item> first = service.myItems(owner, new PageRequest(1));
        Page<Item> second = service.myItems(owner, new PageRequest(2));
        Page<Item> third = service.myItems(owner, new PageRequest(3));
        Page<Item> fourth = service.myItems(owner, new PageRequest(4));

        assertEquals(List.of("Ladder", "Drill", "Tent", "Pressure washer", "Sander"), names(first));
        assertTrue(first.hasNext());
        assertFalse(first.hasPrevious());
        assertEquals(5, second.content().size());
        assertTrue(second.hasNext());
        assertEquals(4, third.content().size());
        assertFalse(third.hasNext());
        assertTrue(third.hasPrevious());
        assertTrue(fourth.isEmpty());
    }

    @Test
    void findByOwner_ofSomeoneWithoutItemsIsEmpty() {
        assertTrue(service.myItems(stranger, new PageRequest(1)).isEmpty());
    }

    @Test
    void getById_returnsTheItemOrRefusesForAnUnknownId() {
        Item ladder = service.getById(1);

        assertEquals("Ladder", ladder.name());
        assertEquals("6-step aluminium ladder", ladder.description());
        assertEquals(0, new BigDecimal("5").compareTo(ladder.costPerDay()));
        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> service.getById(999));
        assertEquals("Item 999 not found.", e.getMessage());
        assertEquals(BusinessRuleException.NOT_FOUND, e.reason());
    }
}
