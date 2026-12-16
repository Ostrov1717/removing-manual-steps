package com.rentaltracker.service;

import com.rentaltracker.common.Page;
import com.rentaltracker.common.PageRequest;
import com.rentaltracker.domain.*;
import com.rentaltracker.logging.EventLog;
import com.rentaltracker.repository.ItemRepository;
import com.rentaltracker.repository.RentalRepository;
import com.rentaltracker.repository.Transactions;
import com.rentaltracker.repository.UserRepository;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

public class RentalService {

    private final Transactions transactions;
    private final UserRepository users;
    private final ItemRepository items;
    private final RentalRepository rentals;
    private final Clock clock;
    private final Validator<NewRental> rentalValidator;
    private final EventLog log;

    public RentalService(Transactions transactions, UserRepository users, ItemRepository items, RentalRepository rentals, Clock clock,
                         Validator<NewRental> rentalValidator, EventLog log) {
        this.transactions = transactions;
        this.users = users;
        this.items = items;
        this.rentals = rentals;
        this.clock = clock;
        this.rentalValidator = rentalValidator;
        this.log = log;
    }

    // Records the rental of an owner's item and sets the item's status to "rented."
    public Rental rentItem(User renter, NewRental request) {
        NewRental valid = rentalValidator.validate(request);
        long itemId = valid.itemId();
        int days = valid.days();

        Instant start = clock.instant();
        // Calendar days in the local zone (with the transition to daylight saving time, "3 days" still correspond to "the same time of day")
        Instant end = ZonedDateTime.ofInstant(start, ZoneId.systemDefault()).plusDays(days).toInstant();

        Rental rental = Failures.storage(() -> transactions.run("Cannot record rental for item " + itemId, connection -> {
            Item item = items.findById(connection, itemId)
                    .orElseThrow(() -> new ValidationException(RentalValidator.ENTITY, "item", "not_found",
                            "Item " + itemId + " does not exist."));

            if (item.ownerId() == renter.id()) {
                throw new ValidationException(RentalValidator.ENTITY, "item", "own_item",
                        "You cannot rent your own item.");
            }
            if (!ItemStateMachine.canApply(item.status(), ItemAction.RENT)) {
                throw new BusinessRuleException(BusinessRuleException.NOT_AVAILABLE, "Item '" + item.name() + "' is not available for rent right now.");
            }

            // Step 1: claim the item. This works only if it is still available (a conditional UPDATE):
            // of two people renting at the same moment only one wins.
            ItemStatus target = ItemStateMachine.next(item.status(), ItemAction.RENT);
            if (!items.changeStatus(connection, itemId, item.status(), target)) {
                throw new BusinessRuleException(BusinessRuleException.CHANGED_MEANWHILE, "Item '" + item.name() + "' was changed meanwhile. Try again.");
            }

            // Step 2: record the rental (if this fails, the status change above is rolled back too)
            return rentals.create(connection, itemId, renter.id(), start, end);
        }));
        // Logged after the transaction has been committed: a rolled-back rental must not appear in the log as created.
        log.info("rental.created", "rental_id", rental.id(), "item_id", rental.itemId(), "renter_id", rental.renterId());
        return rental;
    }

    // Ends the active rental of an owner's item; the item becomes available again.
    public Rental confirmReturn(User owner, long rentalId) {
        Instant now = clock.instant();
        Rental closed = Failures.storage(() -> transactions.run("Cannot confirm return of rental " + rentalId, connection -> {
            Rental rental = rentals.findById(connection, rentalId)
                    .orElseThrow(() -> new BusinessRuleException(BusinessRuleException.NOT_FOUND, "Rental " + rentalId + " not found."));
            Item item = items.findById(connection, rental.itemId())
                    .orElseThrow(() -> new StorageException("Item " + rental.itemId() + " not found"));
            if (item.ownerId() != owner.id()) {
                throw new BusinessRuleException(BusinessRuleException.NOT_YOUR_ITEM, "Rental " + rentalId + " is not for one of your items.");
            }

            // rented -> available, but unlisted remains unlisted:
            ItemStatus target = ItemStateMachine.next(item.status(), ItemAction.RETURN);

            if (!rentals.closeIfActive(connection, rentalId, now)) {
                throw new BusinessRuleException(BusinessRuleException.ALREADY_CLOSED, "Rental " + rentalId + " is already closed.");
            }
            if (target != item.status()
                    && !items.changeStatus(connection, item.id(), item.status(), target)) {
                throw new BusinessRuleException(BusinessRuleException.CHANGED_MEANWHILE, "Item '" + item.name() + "' was changed meanwhile. Try again.");
            }

            return rentals.findById(connection, rentalId)
                    .orElseThrow(() -> new StorageException("Rental " + rentalId + " not found after the update"));
        }));

        log.info("rental.returned", "rental_id", closed.id(), "item_id", closed.itemId(),
                "owner_id", owner.id(), "renter_id", closed.renterId(),
                "late", closed.returnedAt().isAfter(closed.endTime()));
        return closed;
    }

    public Page<RentalDetails> activeRentals(User owner, PageRequest request) {
        return Failures.storage(() -> rentals.findActiveByOwner(owner.id(), request));
    }
}
