package com.rentaltracker.service;

import com.rentaltracker.common.Page;
import com.rentaltracker.common.PageRequest;
import com.rentaltracker.domain.*;
import com.rentaltracker.infrastracture.Database;
import com.rentaltracker.logging.RecordingLog;
import com.rentaltracker.repository.ItemRepository;
import com.rentaltracker.repository.RentalRepository;
import com.rentaltracker.repository.Transactions;
import com.rentaltracker.repository.UserRepository;
import com.rentaltracker.repository.exception.CheckViolationException;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.time.*;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

// Renting on a real SQLite database (a temporary file): the rules, the atomicity and the database-level guard.
class RentalServiceTest {

    private static final Instant NOW = Instant.parse("2026-03-15T10:00:00Z");

    private final Path dbFile;
    private final Transactions transactions;
    private final ItemRepository items;
    private final RentalRepository rentals;
    private final RecordingLog log = new RecordingLog();
    private final UserRepository users;
    private final RentalService service;
    private final User owner;
    private final User renter;
    private final long itemId;

    RentalServiceTest() throws IOException {
        dbFile = Files.createTempFile("rental-test", ".db");
        dbFile.toFile().deleteOnExit();
        Database database = new Database(dbFile.toString());
        database.initSchema();
        transactions = new Transactions(database);
        users = new UserRepository(database);
        items = new ItemRepository(database);
        rentals = new RentalRepository(database);
        service = new RentalService(transactions, users, items, rentals, Clock.fixed(NOW, ZoneOffset.UTC),
                new RentalValidator(), log);
        owner = transactions.run("create", c -> users.create(c, "meelis", "hash"));
        renter = transactions.run("create", c -> users.create(c, "liisa", "hash"));
        itemId = items.create(owner.id(), "Tent", "4-person", new BigDecimal("6"), ItemStatus.AVAILABLE).id();
    }

    private String scalar(String sql) throws SQLException {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + dbFile);
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            return rs.getString(1);
        }
    }

    private User newUser(String name) {
        return transactions.run("create", c -> users.create(c, name, "hash"));
    }

    private Item addItem(User ownedBy, String name) {
        return items.create(ownedBy.id(), name, "", new BigDecimal("5"), ItemStatus.AVAILABLE);
    }

    private RentalService serviceAt(Instant now) {
        return new RentalService(transactions, users, items, rentals, Clock.fixed(now, ZoneOffset.UTC),
                new RentalValidator(), log);
    }

    private ItemStatus status() {
        return items.findById(itemId).orElseThrow().status();
    }

    private ValidationException assertInvalid(User who, NewRental request, String field, String reason) throws SQLException {
        ValidationException e = assertThrows(ValidationException.class, () -> service.rentItem(who, request));
        assertEquals("Rental", e.entity());
        assertEquals(field, e.field());
        assertEquals(reason, e.reason());
        assertEquals("0", scalar("SELECT COUNT(*) FROM rentals"), "nothing may be recorded");
        return e;
    }

    @Test
    void rentRecordsTheRentalForTheRenterAndMarksTheItemRented() {
        Rental rental = service.rentItem(renter, new NewRental(itemId, 3));

        assertEquals(renter.id(), rental.renterId());
        assertEquals(itemId, rental.itemId());
        assertEquals(RentalStatus.ACTIVE, rental.status());
        assertEquals(NOW, rental.startTime());
        assertEquals(ItemStatus.RENTED, status());
    }

    @Test
    void endIsStartPlusCalendarDays() {
        Rental rental = service.rentItem(renter, new NewRental(itemId, 3));

        Instant expected = ZonedDateTime.ofInstant(NOW, ZoneId.systemDefault()).plusDays(3).toInstant();
        assertEquals(expected, rental.endTime());
    }

    @Test
    void rentalIsLogged() {
        Rental rental = service.rentItem(renter, new NewRental(itemId, 2));

        var entry = log.byEvent("rental.created").get(0);
        assertEquals("INFO", entry.level());
        assertEquals(rental.id(), entry.context().get("rental_id"));
        assertEquals(itemId, entry.context().get("item_id"));
        assertEquals(renter.id(), entry.context().get("renter_id"));
    }

    @Test
    void ownerCannotRentTheirOwnItem() throws SQLException {
        assertInvalid(owner, new NewRental(itemId, 3), "item", "own_item");

        assertEquals(ItemStatus.AVAILABLE, status());
    }

    @Test
    void nonexistentItemIsRejected() throws SQLException {
        assertInvalid(renter, new NewRental(9999, 3), "item", "not_found");
    }

    @Test
    void zeroAndNegativeDaysAreRejectedBeforeAnythingIsWritten() throws SQLException {
        assertInvalid(renter, new NewRental(itemId, 0), "days", "not_positive");
        assertInvalid(renter, new NewRental(itemId, -2), "days", "not_positive");
        assertInvalid(renter, new NewRental(itemId, RentalValidator.MAX_DAYS + 1), "days", "too_large");

        assertEquals(ItemStatus.AVAILABLE, status());
    }

    @Test
    void rentedItemCannotBeRentedAgain() throws SQLException {
        service.rentItem(renter, new NewRental(itemId, 3));
        User other = transactions.run("create", c -> new UserRepository(new Database(dbFile.toString()))
                .create(c, "marili", "hash"));

        BusinessRuleException e = assertThrows(BusinessRuleException.class,
                () -> service.rentItem(other, new NewRental(itemId, 1)));

        assertEquals("Item 'Tent' is not available for rent right now.", e.getMessage());
        assertEquals(BusinessRuleException.NOT_AVAILABLE, e.reason());
        assertEquals("1", scalar("SELECT COUNT(*) FROM rentals"));
    }

    @Test
    void unlistedItemCannotBeRented() throws SQLException {
        items.updateStatus(itemId, ItemStatus.UNLISTED);

        assertThrows(BusinessRuleException.class, () -> service.rentItem(renter, new NewRental(itemId, 3)));

        assertEquals("0", scalar("SELECT COUNT(*) FROM rentals"));
        assertEquals(ItemStatus.UNLISTED, status());
    }

    @Test
    void failedRecordingRollsTheStatusBack() throws SQLException {
        User ghost = new User(9999, "ghost", NOW); // not in the database: the foreign key rejects the rental

        assertThrows(StorageException.class, () -> service.rentItem(ghost, new NewRental(itemId, 3)));

        assertEquals(ItemStatus.AVAILABLE, status()); // the status change was rolled back together with the rental
        assertEquals("0", scalar("SELECT COUNT(*) FROM rentals"));
        assertTrue(log.byEvent("rental.created").isEmpty());
    }

    @Test
    void databaseItselfRejectsARentalByTheOwner() throws SQLException {
        // Bypassing the service on purpose: the trigger is the last line of defense.
        assertThrows(CheckViolationException.class, () -> transactions.run("insert",
                c -> rentals.create(c, itemId, owner.id(), NOW, NOW.plusSeconds(3600))));

        assertEquals("0", scalar("SELECT COUNT(*) FROM rentals"));
    }

    @Test
    void databaseAllowsARentalByAnotherUser() throws SQLException {
        transactions.run("insert", c -> rentals.create(c, itemId, renter.id(), NOW, NOW.plusSeconds(3600)));

        assertEquals("1", scalar("SELECT COUNT(*) FROM rentals"));
    }

    @Test
    void afterTheReturnTheItemCanBeRentedAgain() throws SQLException {
        Rental first = service.rentItem(renter, new NewRental(itemId, 3));

        Rental closed = service.confirmReturn(owner, first.id());

        assertEquals(RentalStatus.CLOSED, closed.status());
        assertEquals(ItemStatus.AVAILABLE, status());
        service.rentItem(renter, new NewRental(itemId, 1));
        assertEquals("2", scalar("SELECT COUNT(*) FROM rentals")); // the history is kept
        assertFalse(log.byEvent("rental.returned").isEmpty());
    }

    // ---------- confirmReturn ----------

    @Test
    void confirmReturn_closesTheRentalAndMakesTheItemAvailable() throws SQLException {
        Rental rental = service.rentItem(renter, new NewRental(itemId, 3));

        Rental closed = service.confirmReturn(owner, rental.id());

        assertEquals(RentalStatus.CLOSED, closed.status());
        assertEquals(NOW, closed.returnedAt());
        assertEquals(ItemStatus.AVAILABLE, status());
        assertEquals("1", scalar("SELECT COUNT(*) FROM rentals"), "the history is kept");
        var entry = log.byEvent("rental.returned").get(0);
        assertEquals("INFO", entry.level());
        assertEquals(rental.id(), entry.context().get("rental_id"));
        assertEquals(owner.id(), entry.context().get("owner_id"));
        assertEquals(renter.id(), entry.context().get("renter_id"));
        assertEquals(false, entry.context().get("late"));
    }

    @Test
    void confirmReturn_afterTheEndDateIsLoggedAsLate() {
        Rental rental = service.rentItem(renter, new NewRental(itemId, 1));
        Instant returnTime = NOW.plus(Duration.ofDays(5));

        Rental closed = serviceAt(returnTime).confirmReturn(owner, rental.id());

        assertEquals(returnTime, closed.returnedAt());
        assertEquals(true, log.byEvent("rental.returned").get(0).context().get("late"));
    }

    @Test
    void confirmReturn_ofSomeoneElsesItemIsRefusedAndNothingChanges() throws SQLException {
        Rental rental = service.rentItem(renter, new NewRental(itemId, 3));

        BusinessRuleException e = assertThrows(BusinessRuleException.class,
                () -> service.confirmReturn(renter, rental.id())); // the renter is not the owner

        assertEquals("Rental " + rental.id() + " is not for one of your items.", e.getMessage());
        assertEquals(BusinessRuleException.NOT_YOUR_ITEM, e.reason());
        assertEquals(ItemStatus.RENTED, status());
        assertEquals("active", scalar("SELECT status FROM rentals"));
        assertTrue(log.byEvent("rental.returned").isEmpty());
    }

    @Test
    void confirmReturn_ofAnUnknownRentalIsRefused() {
        BusinessRuleException e = assertThrows(BusinessRuleException.class, () -> service.confirmReturn(owner, 9999));

        assertEquals("Rental 9999 not found.", e.getMessage());
        assertEquals(BusinessRuleException.NOT_FOUND, e.reason());
    }

    @Test
    void confirmReturn_secondTimeIsRefusedAndTheReturnTimeIsNotOverwritten() throws SQLException {
        Rental rental = service.rentItem(renter, new NewRental(itemId, 3));
        service.confirmReturn(owner, rental.id());
        String firstReturnTime = scalar("SELECT returned_at FROM rentals");

        assertThrows(BusinessRuleException.class,
                () -> serviceAt(NOW.plus(Duration.ofDays(1))).confirmReturn(owner, rental.id()));

        assertEquals(firstReturnTime, scalar("SELECT returned_at FROM rentals"));
        assertEquals(ItemStatus.AVAILABLE, status());
        assertEquals(1, log.byEvent("rental.returned").size());
    }

    @Test
    void confirmReturn_ofAnUnlistedItemKeepsItUnlisted() {
        Rental rental = service.rentItem(renter, new NewRental(itemId, 3));
        items.updateStatus(itemId, ItemStatus.UNLISTED); // the owner delisted the item while it was rented

        Rental closed = service.confirmReturn(owner, rental.id());

        assertEquals(RentalStatus.CLOSED, closed.status());
        assertEquals(ItemStatus.UNLISTED, status());
    }

    @Test
    void confirmReturn_secondTimeForAnUnlistedItemSaysTheRentalIsClosed() {
        Rental rental = service.rentItem(renter, new NewRental(itemId, 3));
        items.updateStatus(itemId, ItemStatus.UNLISTED);
        service.confirmReturn(owner, rental.id());

        BusinessRuleException e = assertThrows(BusinessRuleException.class,
                () -> service.confirmReturn(owner, rental.id()));

        assertEquals("Rental " + rental.id() + " is already closed.", e.getMessage());
        assertEquals(BusinessRuleException.ALREADY_CLOSED, e.reason());
        assertEquals(ItemStatus.UNLISTED, status());
    }

    // ---------- activeRentals ----------

    @Test
    void activeRentals_showsOnlyActiveRentalsOfTheOwnersItemsOrderedByEndDate() {
        User marili = newUser("marili");
        Item ladder = addItem(owner, "Ladder");
        Item foreign = addItem(renter, "Drill"); // belongs to liisa, so it is not in meelis's list
        service.rentItem(renter, new NewRental(itemId, 5));                   // Tent, ends last
        Rental ladderRental = service.rentItem(marili, new NewRental(ladder.id(), 2)); // ends first
        service.rentItem(marili, new NewRental(foreign.id(), 1));

        Page<RentalDetails> page = service.activeRentals(owner, new PageRequest(1));

        assertEquals(List.of("Ladder", "Tent"), page.content().stream().map(RentalDetails::itemName).toList());
        assertEquals(List.of("marili", "liisa"), page.content().stream().map(RentalDetails::renterName).toList());
        assertEquals(NOW, page.content().get(0).startTime());
        assertFalse(page.hasNext());

        service.confirmReturn(owner, ladderRental.id());

        assertEquals(List.of("Tent"), service.activeRentals(owner, new PageRequest(1)).content().stream()
                .map(RentalDetails::itemName).toList(), "a returned rental leaves the list");
    }

    @Test
    void activeRentals_ofSomeoneWithoutRentedOutItemsIsEmpty() {
        service.rentItem(renter, new NewRental(itemId, 3));

        Page<RentalDetails> page = service.activeRentals(newUser("siim"), new PageRequest(1));

        assertTrue(page.isEmpty());
        assertFalse(page.hasNext());
    }

    @Test
    void activeRentals_arePagedByFive() {
        for (int i = 1; i <= 6; i++) {
            service.rentItem(renter, new NewRental(addItem(owner, "Item " + i).id(), 1)); // the same end time: order by rental id
        }

        Page<RentalDetails> first = service.activeRentals(owner, new PageRequest(1));
        Page<RentalDetails> second = service.activeRentals(owner, new PageRequest(2));

        assertEquals(PageRequest.PAGE_SIZE, first.content().size());
        assertTrue(first.hasNext());
        assertEquals("Item 1", first.content().get(0).itemName());
        assertEquals(List.of("Item 6"), second.content().stream().map(RentalDetails::itemName).toList());
        assertFalse(second.hasNext());
        assertTrue(second.hasPrevious());
    }
}
