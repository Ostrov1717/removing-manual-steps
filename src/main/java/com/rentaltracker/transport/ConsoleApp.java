package com.rentaltracker.transport;

import com.rentaltracker.domain.*;
import com.rentaltracker.logging.EventLog;
import com.rentaltracker.service.*;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.NoSuchElementException;

public class ConsoleApp {

    private static final DateTimeFormatter LOCAL_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private final ConsoleIo io;
    private final PagedMenu menu;
    private final ItemService itemService;
    private final RentalService rentalService;
    private final AuthService authService;
    private final ListingService listingService;
    private final EventLog log;

    public ConsoleApp(ConsoleIo io, ItemService itemService,
                      RentalService rentalService, AuthService authService, ListingService listingService, EventLog log) {
        this.io = io;
        this.menu = new PagedMenu(io);
        this.itemService = itemService;
        this.rentalService = rentalService;
        this.authService = authService;
        this.listingService = listingService;
        this.log = log;
    }


    public void run() {
        try {
            User user = authenticate();
            mainMenu(user);
        } catch (NoSuchElementException e) {
            io.println();
            io.println("Input closed. Bye.");
            log.info("input.closed");
        } catch (RuntimeException e) {
            report("session", e, "exit");
        }
    }

    // ---------- Log in / Register ----------

    private User authenticate() {
        while (true) {
            io.println();
            io.println("=== Rental tracker ===");
            io.println("Do you have an account?");
            io.println("1) Log in");
            io.println("2) Register");

            int choice = io.readChoice(2);
            String op = choice == 1 ? "auth.login" : "auth.register";
            try {
                return choice == 1 ? login() : register();
            } catch (NoSuchElementException e) {
                throw e;
            } catch (RuntimeException e) {
                report(op, e, "start_menu");
            }
        }
    }

    private User login() {
        io.println();
        io.println("=== Log in ===");
        String name = io.prompt("Username: ");
        String password = io.readPassword("Password: ");
        User user = authService.login(new Credentials(name, password));
        io.println("Welcome back, " + user.username() + "!");
        return user;
    }

    private User register() {
        io.println();
        io.println("=== Register ===");
        String name = io.prompt("Username: ");
        String password = io.readPassword("Password: ");
        User user = authService.register(new NewUser(name, password));
        io.println("Welcome, " + user.username() + "! Your account has been created.");
        return user;
    }

    // ---------- Main menu ----------

    private void mainMenu(User user) {
        while (true) {
            io.println();
            io.println("=== Rental tracker ===");
            io.println("1) List an item");
            io.println("2) View my inventory");
            io.println("3) Browse listings");
            io.println("4) Confirm a return");
            io.println("5) Exit");

            switch (io.readChoice(5)) {
                case 1 -> safely("item.list", () -> listItem(user));
                case 2 -> safely("inventory.view", () -> viewInventory(user));
                case 3 -> safely("listing.browse", () -> browseListing(user));
                case 4 -> safely("rental.return", () -> confirmReturn(user));
                default -> {
                    io.println("Bye.");
                    return;
                }
            }
        }
    }

    private void safely(String operation, Runnable action) {
        try {
            action.run();
        } catch (NoSuchElementException e) {
            throw e;
        } catch (RuntimeException e) {
            report(operation, e, "menu");
        }
    }

    // ---------- 1. List an item ----------

    private void listItem(User owner) {
        io.println("");
        io.println("=== List an item ===");
        String name = io.prompt("Name: ");
        String description = io.prompt("Description (may be empty): ");
        BigDecimal cost = io.readCost("Cost per day: ");

        Item item = itemService.listItem(owner, new NewItem(name, description, cost));
        io.println("Item listed: " + item.name() + ", " + money(item.costPerDay()) + " per day.");
    }

    // ---------- 2. View my inventory (paging) ----------

    private void viewInventory(User owner) {
        menu.browse("My inventory", "You have no items yet.",
                request -> itemService.myItems(owner, request),
                item -> new String[]{item.name(), statusText(item.status())},
                item -> {
                    showItemCard(owner, item.id());
                    return true;
                });
    }

    // Item card. Displays only the action currently permitted according to the state machine:
    // "Delist" for items that are "available" or "rented"; "Relist" for items that are "unlisted." The card is re-rendered after the action is performed.
    private void showItemCard(User owner, long itemId) {
        while (true) {
            Item item = itemService.myItem(owner, itemId);

            printItemCard(item.name(), item.description(), item.costPerDay(), item.status(),
                    owner.username(), item.createdAt());

            ItemAction action = ItemStateMachine.canApply(item.status(), ItemAction.DELIST)
                    ? ItemAction.DELIST
                    : ItemAction.RELIST;
            io.println("1) " + (action == ItemAction.DELIST ? "Delist" : "Relist"));
            io.println("2) Back to list");

            if (io.readChoice(2) == 2) {
                return;
            }
            try {
                Item changed = action == ItemAction.DELIST
                        ? itemService.delist(owner, itemId)
                        : itemService.relist(owner, itemId);
                io.println("'" + changed.name() + "' is now " + statusText(changed.status()) + ".");
            } catch (BusinessRuleException e) {
                report("item." + action.name().toLowerCase(Locale.ROOT), e, "card");
            }
        }
    }

    // The card of an item: the same for your own items and for other users' listings.
    private void printItemCard(String name, String description, BigDecimal costPerDay, ItemStatus status,
                               String ownerName, java.time.Instant listedAt) {
        io.println();
        io.println("=== " + name + " ===");
        printFields(
                "description", description.isEmpty() ? "-" : description,
                "cost per day", costPerDay.toPlainString(),
                "status", statusText(status),
                "owner", ownerName,
                "listed", LOCAL_TIME.format(listedAt));
        io.println();
    }

    // ---------- 3. Browse listings (paging) ----------

    // Available items of OTHER users
    private void browseListing(User viewer) {
        menu.browse("Listings", "There are no listings from other users right now.",
                request -> listingService.browse(viewer, request),
                listing -> new String[]{listing.name(), money(listing.costPerDay()) + "/day", listing.ownerName()},
                listing -> {
                    showListingCard(viewer, listing.id());
                    return true; // the list is read again: the item may have been rented in the meantime
                });
    }

    private void showListingCard(User viewer, long itemId) {
        while (true) {
            Listing listing = listingService.get(itemId);
            printItemCard(listing.name(), listing.description(), listing.costPerDay(), listing.status(),
                    listing.ownerName(), listing.createdAt());

            boolean canRent = listing.status() == ItemStatus.AVAILABLE;
            if (canRent) {
                io.println("1) Rent");
                io.println("2) Back to list");
            } else {
                io.println("1) Back to list");
            }
            int choice = io.readChoice(canRent ? 2 : 1);
            if (!canRent || choice == 2) {
                return;
            }
            int days = io.readInt("Days (" + RentalValidator.MIN_DAYS + "-" + RentalValidator.MAX_DAYS + "): ");
            try {
                Rental rental = rentalService.rentItem(viewer, new NewRental(itemId, days));
                BigDecimal total = listing.costPerDay().multiply(BigDecimal.valueOf(days));
                io.println("You rented '" + listing.name() + "' from " + listing.ownerName()
                        + " until " + LOCAL_TIME.format(rental.endTime())
                        + ". Total: " + money(total));
                return; // the item is rented now: back to the list, where it is no longer shown
            } catch (BusinessRuleException e) {
                report("rental.create", e, "card"); // stay on the card (it will show the current state)
            }
        }
    }

    // ---------- 4. Confirm a return ----------

    private void confirmReturn(User owner) {
        menu.browse("Confirm a return", "You have no active rentals.",
                request -> rentalService.activeRentals(owner, request),
                (RentalDetails r) -> new String[]{r.itemName(), "renter " + r.renterName()},
                details -> {
                    showReturnCard(owner, details);
                    return true;
                });
    }

    private void showReturnCard(User owner, RentalDetails details) {
        io.println();
        io.println("=== " + details.itemName() + " ===");
        printFields(
                "renter", details.renterName(),
                "start", LOCAL_TIME.format(details.startTime()),
                "end", LOCAL_TIME.format(details.endTime()),
                "status", "active");

        // This list contains only active rentals.
        io.println();
        io.println("1) Confirm return");
        io.println("2) Back to list");

        if (io.readChoice(2) == 2) {
            return;
        }
        try {
            Rental closed = rentalService.confirmReturn(owner, details.rentalId());
            io.println("Return confirmed at " + LOCAL_TIME.format(closed.returnedAt())
                    + (closed.returnedAt().isAfter(closed.endTime()) ? " (returned late)." : "."));
        } catch (BusinessRuleException e) {
            report("rental.return", e, "list");
        }
    }

    private void printFields(String... labelsAndValues) {
        int width = 0;
        for (int i = 0; i < labelsAndValues.length; i += 2) {
            width = Math.max(width, labelsAndValues[i].length());
        }
        for (int i = 0; i < labelsAndValues.length; i += 2) {
            io.println(String.format("%-" + (width + 2) + "s", labelsAndValues[i]) + labelsAndValues[i + 1]);
        }
    }

    private static String statusText(ItemStatus status) {
        return status.name().toLowerCase(Locale.ROOT);
    }

    private static String money(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return (stripped.scale() <= 0 ? stripped.setScale(0) : value.setScale(2)).toPlainString();
    }

    private void report(String op, RuntimeException e, String outcome) {
        switch (e) {
            case ValidationException v -> {
                log.warn("validation.failed", "entity", v.entity(), "field", v.field(), "reason", v.reason(),
                        "op", op, "outcome", outcome);
                io.println("Cannot do that: " + v.getMessage());
            }
            case AuthenticationException a -> {
                log.warn("auth.failed", "op", op, "reason", a.reason(), "outcome", outcome);
                io.println("Cannot do that: " + a.getMessage());
            }
            case BusinessRuleException b -> {
                log.warn("rule.violated", "op", op, "reason", b.reason(), "outcome", outcome);
                io.println("Cannot do that: " + b.getMessage());
            }
            case StorageException s -> {
                log.error("db.query", s, "op", op, "error", "database_error", "outcome", outcome);
                io.println("Database error: " + s.getMessage());
            }
            default -> {
                log.error("unexpected", e, "op", op, "outcome", outcome);
                io.println("Unexpected error. Details are in the log.");
            }
        }
    }
}
