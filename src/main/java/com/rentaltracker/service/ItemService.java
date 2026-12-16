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

import java.util.Locale;

public class ItemService {

    private final Transactions transactions;
    private final ItemRepository items;
    private final RentalRepository rentals;
    private final Validator<NewItem> validator;
    private final EventLog log;

    public ItemService(Transactions transactions, ItemRepository items, RentalRepository rentals, Validator<NewItem> validator, EventLog log) {
        this.transactions = transactions;
        this.items = items;
        this.rentals = rentals;
        this.validator = validator;
        this.log = log;
    }

    // Creates an item in the initial state of available
    public Item listItem(User owner, NewItem input) {
        NewItem valid = validator.validate(input);
        Item item = Failures.storage(() -> items.create(owner.id(),
                valid.name(),
                valid.description(),
                valid.costPerDay(),
                ItemStateMachine.initial()));
        log.info("item.listed", "item_id", item.id(), "owner_id", owner.id());
        return item;
    }

    // Removes an item from publication (available or rented -> unlisted).
    public Item delist(User owner, long itemId) {
        return changeStatus(owner, itemId, ItemAction.DELIST);
    }

    // Returns an item to the list (unlisted -> available), provided it is not currently out on rent.
    public Item relist(User owner, long itemId) {
        return changeStatus(owner, itemId, ItemAction.RELIST);
    }

    // The inventory of the user: ONLY his own items (the owner is taken from the logged-in user, not from the input).
    public Page<Item> myItems(User owner, PageRequest request) {
        return Failures.storage(() -> items.findByOwner(owner.id(), request));
    }

    // One item of the user's inventory. Someone else's item is reported exactly like a missing one,
    // so the existence of other users' items is not revealed.
    public Item myItem(User owner, long itemId) {
        return Failures.storage(() -> items.findById(itemId)
                .filter(i -> i.ownerId() == owner.id())
                .orElseThrow(() -> new BusinessRuleException(BusinessRuleException.NOT_YOUR_ITEM, "Item " + itemId + " is not one of your items.")));
    }

    private Item changeStatus(User owner, long itemId, ItemAction action) {
        return Failures.storage(() -> transactions.run("Cannot " + action.name().toLowerCase(Locale.ROOT) + " item " + itemId, connection -> {
            Item item = items.findById(connection, itemId)
                    .filter(i -> i.ownerId() == owner.id())
                    .orElseThrow(() -> new BusinessRuleException(BusinessRuleException.NOT_YOUR_ITEM, "Item " + itemId + " is not one of your items."));

            ItemStatus target = ItemStateMachine.next(item.status(), action);

            // Data-dependent rule: an item is removed from the listing (unlisted) while on rent;
            // it can only be returned to the listing after it has been returned
            if (action == ItemAction.RELIST && rentals.hasActiveRental(connection, itemId)) {
                throw new BusinessRuleException(BusinessRuleException.STILL_RENTED,
                        "Item '" + item.name() + "' is still rented out. Confirm the return first.");
            }

            if (!items.changeStatus(connection, itemId, item.status(), target)) {
                throw new BusinessRuleException(BusinessRuleException.CHANGED_MEANWHILE, "Item '" + item.name() + "' was changed meanwhile. Try again.");
            }
            return items.findById(connection, itemId)
                    .orElseThrow(() -> new StorageException("Item " + itemId + " not found after update"));
        }));
    }

    public Item getById(long itemId) {
        return Failures.storage(() -> items.findById(itemId))
                .orElseThrow(() -> new BusinessRuleException(BusinessRuleException.NOT_FOUND, "Item " + itemId + " not found."));
    }
}
