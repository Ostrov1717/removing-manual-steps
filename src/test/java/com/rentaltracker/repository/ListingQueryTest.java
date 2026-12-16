package com.rentaltracker.repository;

import com.rentaltracker.common.Page;
import com.rentaltracker.common.PageRequest;
import com.rentaltracker.domain.ItemStatus;
import com.rentaltracker.domain.Listing;
import com.rentaltracker.domain.User;
import com.rentaltracker.infrastracture.Database;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

// The listings query on a real SQLite database (a temporary file).
class ListingQueryTest {

    private final ItemRepository items;
    private final User liisa;
    private final User meelis;

    ListingQueryTest() throws IOException {
        var file = Files.createTempFile("listing-test", ".db");
        file.toFile().deleteOnExit();
        Database database = new Database(file.toString());
        database.initSchema();
        UserRepository users = new UserRepository(database);
        items = new ItemRepository(database);
        Transactions tx = new Transactions(database);
        liisa = tx.run("create", c -> users.create(c, "liisa"));
        meelis = tx.run("create", c -> users.create(c, "meelis"));
    }

    private long add(User owner, String name, String cost, ItemStatus status) {
        return items.create(owner.id(), name, "desc of " + name, new BigDecimal(cost), status).id();
    }

    private static List<String> names(Page<Listing> page) {
        return page.content().stream().map(Listing::name).toList();
    }

    @Test
    void showsOnlyAvailableItemsOfOtherUsersWithOwnerName() {
        add(meelis, "Pressure washer", "8", ItemStatus.AVAILABLE);
        add(liisa, "My own ladder", "5", ItemStatus.AVAILABLE);
        add(meelis, "Tent", "6", ItemStatus.AVAILABLE);

        Page<Listing> page = items.findAvailableListings(liisa.id(), PageRequest.firstPage());

        assertEquals(List.of("Pressure washer", "Tent"), names(page));
        assertEquals("meelis", page.content().get(0).ownerName());
        assertEquals(meelis.id(), page.content().get(0).ownerId());
        assertEquals(new BigDecimal("8.00"), page.content().get(0).costPerDay());
    }

    @Test
    void rentedAndUnlistedItemsAreNotShown() {
        add(meelis, "Visible", "1", ItemStatus.AVAILABLE);
        add(meelis, "Rented out", "2", ItemStatus.RENTED);
        add(meelis, "Unlisted", "3", ItemStatus.UNLISTED);

        assertEquals(List.of("Visible"), names(items.findAvailableListings(liisa.id(), PageRequest.firstPage())));
    }

    @Test
    void ownItemsAreExcludedForTheOwnerButVisibleToOthers() {
        add(liisa, "Liisa's drill", "4", ItemStatus.AVAILABLE);

        assertTrue(items.findAvailableListings(liisa.id(), PageRequest.firstPage()).content().isEmpty());
        assertEquals(List.of("Liisa's drill"), names(items.findAvailableListings(meelis.id(), PageRequest.firstPage())));
    }

    @Test
    void emptyWhenThereIsNothingToShow() {
        Page<Listing> page = items.findAvailableListings(liisa.id(), PageRequest.firstPage());

        assertTrue(page.content().isEmpty());
        assertFalse(page.hasNext());
        assertFalse(page.hasPrevious());
    }

    @Test
    void itemsAreOrderedByIdAndPagedByFive() {
        for (int i = 1; i <= 7; i++) {
            add(meelis, "Item " + i, "1", ItemStatus.AVAILABLE);
        }

        Page<Listing> first = items.findAvailableListings(liisa.id(), PageRequest.firstPage());
        assertEquals(List.of("Item 1", "Item 2", "Item 3", "Item 4", "Item 5"), names(first));
        assertTrue(first.hasNext());
        assertFalse(first.hasPrevious());

        Page<Listing> second = items.findAvailableListings(liisa.id(), PageRequest.firstPage().next());
        assertEquals(List.of("Item 6", "Item 7"), names(second));
        assertFalse(second.hasNext());
        assertTrue(second.hasPrevious());
    }

    @Test
    void exactlyFiveItemsHaveNoNextPage() {
        for (int i = 1; i <= 5; i++) {
            add(meelis, "Item " + i, "1", ItemStatus.AVAILABLE);
        }

        assertFalse(items.findAvailableListings(liisa.id(), PageRequest.firstPage()).hasNext());
    }

    @Test
    void listingByIdIsFoundInAnyStatusWithOwnerName() {
        long rented = add(meelis, "Rented out", "2", ItemStatus.RENTED);

        Listing listing = items.findListingById(rented).orElseThrow();

        assertEquals("Rented out", listing.name());
        assertEquals(ItemStatus.RENTED, listing.status());
        assertEquals("meelis", listing.ownerName());
        assertEquals("desc of Rented out", listing.description());
    }

    @Test
    void unknownListingIsEmpty() {
        assertTrue(items.findListingById(9999).isEmpty());
    }
}
