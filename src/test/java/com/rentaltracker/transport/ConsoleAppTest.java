package com.rentaltracker.transport;

import com.rentaltracker.common.Page;
import com.rentaltracker.common.PageRequest;
import com.rentaltracker.domain.*;
import com.rentaltracker.logging.RecordingLog;
import com.rentaltracker.repository.ItemRepository;
import com.rentaltracker.repository.RentalRepository;
import com.rentaltracker.repository.Transactions;
import com.rentaltracker.repository.UserRepository;
import com.rentaltracker.security.PasswordHasher;
import com.rentaltracker.service.*;
import com.rentaltracker.support.ScriptedConsole;
import com.rentaltracker.support.TestDb;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.*;
import java.time.format.DateTimeFormatter;

import static org.junit.jupiter.api.Assertions.*;

// The menus of ConsoleApp driven by a script of typed lines. Real ConsoleIo, real services, real SQLite database:
// only the password hasher is replaced (bcrypt is slow and is tested in AuthServiceTest) and, where a failure
// must be provoked, a service method is overridden.
class ConsoleAppTest {

    private static final Instant NOW = Instant.parse("2026-03-15T10:00:00Z");
    private static final String PASSWORD = "secret1";
    private static final DateTimeFormatter LOCAL_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private static final String START_MENU = """

            === Rental tracker ===
            Do you have an account?
            1) Log in
            2) Register
            """;
    private static final String MAIN_MENU = """

            === Rental tracker ===
            1) List an item
            2) View my inventory
            3) Browse listings
            4) Confirm a return
            5) Exit
            """;

    @TempDir
    Path tempDir;

    private TestDb db;
    private Transactions transactions;
    private UserRepository users;
    private ItemRepository items;
    private RentalRepository rentals;
    private final RecordingLog log = new RecordingLog();
    private final MutableClock clock = new MutableClock(NOW);
    private ItemService itemService;
    private RentalService rentalService;
    private AuthService authService;
    private ListingService listingService;

    @BeforeEach
    void setUp() {
        db = new TestDb(tempDir);
        transactions = new Transactions(db.database());
        users = new UserRepository(db.database());
        items = new ItemRepository(db.database());
        rentals = new RentalRepository(db.database());
        itemService = new ItemService(transactions, items, rentals, new ItemValidator(), log);
        rentalService = new RentalService(transactions, users, items, rentals, clock, new RentalValidator(), log);
        authService = new AuthService(transactions, users, new PlainHasher(), new UserValidator(),
                new CredentialsValidator(), log);
        listingService = new ListingService(items);
    }

    // ---------- helpers ----------

    // A clock that the test can move forward (a late return).
    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void set(Instant value) {
            this.now = value;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    // Not a real hash: "hash:" + password. Enough to tell a right password from a wrong one.
    private static final class PlainHasher implements PasswordHasher {
        @Override
        public String hash(String password) {
            return "hash:" + password;
        }

        @Override
        public boolean matches(String password, String passwordHash) {
            return passwordHash != null && passwordHash.equals("hash:" + password);
        }
    }

    private User register(String name) {
        return authService.register(new NewUser(name, PASSWORD));
    }

    private Item addItem(User owner, String name, String cost, ItemStatus status) {
        return items.create(owner.id(), name, "", new BigDecimal(cost), status);
    }

    private String[] loginAs(User user, String... lines) {
        String[] script = new String[lines.length + 3];
        script[0] = "1";
        script[1] = user.username();
        script[2] = PASSWORD;
        System.arraycopy(lines, 0, script, 3, lines.length);
        return script;
    }

    private ConsoleApp app(ScriptedConsole console) {
        return new ConsoleApp(console.io(), itemService, rentalService, authService, listingService, log);
    }

    private String run(String... lines) {
        ScriptedConsole console = new ScriptedConsole(lines);
        app(console).run();
        return console.output();
    }

    private String runAs(User user, String... lines) {
        return run(loginAs(user, lines));
    }

    // Spaces are collapsed: the tests check the words of a row, not the width of its columns.
    private static String squash(String text) {
        return text.replaceAll(" +", " ");
    }

    private static String time(Instant instant) {
        return LOCAL_TIME.format(instant);
    }

    private static Instant daysLater(Instant start, int days) {
        return ZonedDateTime.ofInstant(start, ZoneId.systemDefault()).plusDays(days).toInstant();
    }

    private RecordingLog.Entry logged(String event) {
        assertEquals(1, log.byEvent(event).size(), "expected exactly one '" + event + "' record in " + log.entries());
        return log.byEvent(event).getFirst();
    }

    private void assertNoErrorsLogged() {
        assertEquals(0, log.entries().stream().filter(e -> e.level().equals("ERROR")).count(), log.entries().toString());
    }

    // ================= Start menu: log in / register =================

    @Test
    void startMenu_registerCreatesAccountAndOpensMainMenu() {
        String output = run("2", "bob", PASSWORD, "5");

        assertTrue(output.startsWith(START_MENU), output);
        assertTrue(output.contains("=== Register ===\nUsername: Password: Welcome, bob! Your account has been created.\n"), output);
        assertTrue(output.contains(MAIN_MENU), output);
        assertTrue(output.endsWith("Bye.\n"), output);
        assertEquals(2, db.count("SELECT COUNT(*) FROM users WHERE username = 'bob'"));
        assertEquals("hash:" + PASSWORD, db.text("SELECT password FROM users WHERE username = 'bob'"));
        assertTrue(logged("user.registered").context().containsKey("user_id"));
    }

    @Test
    void register_takenName_isRejectedIgnoringCase_andStartMenuIsShownAgain() {
        register("bob");
        log.entries().clear();

        String output = run("2", "BOB", PASSWORD, "2", "carl", PASSWORD, "5");

        assertTrue(output.contains("Cannot do that: Username 'BOB' is already taken.\n"), output);
        assertEquals(2, count(output, START_MENU), "the start menu comes back after the rejection");
        assertTrue(output.contains("Welcome, carl!"), output);
        assertEquals(2, db.count("SELECT COUNT(*) FROM users"));
        RecordingLog.Entry warning = logged("rule.violated");
        assertEquals("WARN", warning.level());
        assertEquals("auth.register", warning.context().get("op"));
        assertEquals("username_taken", warning.context().get("reason"));
        assertEquals("start_menu", warning.context().get("outcome"));
    }

    @Test
    void register_shortPassword_isRejectedWithTheValidationLogRecord() {
        String output = run("2", "bob", "12");

        assertTrue(output.contains("Cannot do that: Password must be at least 4 characters.\n"), output);
        assertEquals(0, db.count("SELECT COUNT(*) FROM users"));
        RecordingLog.Entry warning = logged("validation.failed");
        assertEquals("WARN", warning.level());
        assertEquals("User", warning.context().get("entity"));
        assertEquals("password", warning.context().get("field"));
        assertEquals("too_short", warning.context().get("reason"));
    }

    @Test
    void login_rightPairOpensMainMenu() {
        register("bob");

        String output = run("1", "bob", PASSWORD, "5");

        assertTrue(output.contains("=== Log in ===\nUsername: Password: Welcome back, bob!\n"), output);
        assertTrue(output.contains(MAIN_MENU), output);
        assertEquals(1, log.byEvent("user.logged_in").size());
    }

    @Test
    void login_isCaseInsensitiveForTheUsername() {
        register("bob");

        assertTrue(run("1", "  BOB ", PASSWORD, "5").contains("Welcome back, bob!"));
    }

    @Test
    void login_wrongPasswordAndUnknownUserGetTheSameMessage_theRealReasonGoesToTheLog() {
        register("bob");
        log.entries().clear();

        String output = run("1", "bob", "wrong-one", "1", "ghost", "whatever");

        assertEquals(2, count(output, "Cannot do that: Invalid username or password.\n"), output);
        assertEquals(3, count(output, START_MENU), "the start menu is shown again after each rejection");
        assertFalse(output.contains("Welcome"), output);
        var failures = log.byEvent("auth.failed");
        assertEquals(2, failures.size(), log.entries().toString());
        assertEquals("wrong_password", failures.get(0).context().get("reason"));
        assertEquals("unknown_user", failures.get(1).context().get("reason"));
        assertEquals("WARN", failures.get(0).level());
        assertEquals("auth.login", failures.get(0).context().get("op"));
    }

    @Test
    void login_blankUsername_isRejectedByTheValidator() {
        String output = run("1", "   ", PASSWORD);

        assertTrue(output.contains("Cannot do that: Username must not be empty.\n"), output);
        RecordingLog.Entry warning = logged("validation.failed");
        assertEquals("User", warning.context().get("entity"));
        assertEquals("username", warning.context().get("field"));
        assertEquals("empty", warning.context().get("reason"));
    }

    @Test
    void passwordNeverAppearsInTheLogOrTheOutput_whenTheTerminalHidesIt() {
        register("bob");

        ScriptedConsole console = new ScriptedConsole(prompt -> PASSWORD.toCharArray(), "1", "bob", "5");
        app(console).run();

        assertTrue(console.output().contains("Welcome back, bob!"), console.output());
        assertFalse(console.output().contains(PASSWORD), "the hidden password must not be printed");
        assertFalse(log.entries().toString().contains(PASSWORD), "the password must not be logged");
    }

    // ================= End of input / unexpected failures =================

    @Test
    void closedInputAtTheStartMenu_endsTheProgramQuietly() {
        String output = run();

        assertTrue(output.endsWith("Input closed. Bye.\n"), output);
        assertEquals("INFO", logged("input.closed").level());
        assertNoErrorsLogged();
    }

    @Test
    void closedInputInsideAnAction_endsTheProgramQuietly() {
        User bob = register("bob");

        String output = runAs(bob, "1", "Drill");

        assertTrue(output.contains("=== List an item ==="), output);
        assertTrue(output.endsWith("Input closed. Bye.\n"), output);
        assertEquals(1, log.byEvent("input.closed").size());
        assertNoErrorsLogged();
        assertEquals(0, db.count("SELECT COUNT(*) FROM listed_items"));
    }

    @Test
    void closedInputAtTheHiddenPasswordPrompt_endsTheProgramQuietly() {
        // Ctrl+D at a terminal password prompt: it used to be reported as "Unexpected error".
        ScriptedConsole console = new ScriptedConsole(prompt -> null, "1", "bob");

        app(console).run();

        assertTrue(console.output().endsWith("Input closed. Bye.\n"), console.output());
        assertFalse(console.output().contains("Unexpected error"), console.output());
        assertNoErrorsLogged();
    }

    @Test
    void unexpectedErrorBeforeTheMainMenu_isReportedAndTheStartMenuReturns() {
        AuthService broken = new AuthService(transactions, users, new PlainHasher(), new UserValidator(),
                new CredentialsValidator(), log) {
            @Override
            public User login(Credentials input) {
                throw new IllegalStateException("boom");
            }
        };
        ScriptedConsole console = new ScriptedConsole("1", "bob", PASSWORD);

        new ConsoleApp(console.io(), itemService, rentalService, broken, listingService, log).run();

        String output = console.output();
        assertTrue(output.contains("Unexpected error. Details are in the log.\n"), output);
        assertFalse(output.contains("boom"), "internal details are not shown to the user");
        assertEquals(2, count(output, START_MENU));
        RecordingLog.Entry error = logged("unexpected");
        assertEquals("ERROR", error.level());
        assertEquals("auth.login", error.context().get("op"));
        assertEquals("start_menu", error.context().get("outcome"));
        assertEquals("IllegalStateException", error.context().get("exception"));
    }

    @Test
    void unexpectedErrorInAMenuAction_returnsToTheMainMenu() {
        User bob = register("bob");
        ItemService broken = new ItemService(transactions, items, rentals, new ItemValidator(), log) {
            @Override
            public Page<Item> myItems(User owner, PageRequest request) {
                throw new IllegalStateException("boom");
            }
        };
        ScriptedConsole console = new ScriptedConsole(loginAs(bob, "2", "5"));

        new ConsoleApp(console.io(), broken, rentalService, authService, listingService, log).run();

        String output = console.output();
        assertTrue(output.contains("Unexpected error. Details are in the log.\n"), output);
        assertEquals(2, count(output, MAIN_MENU), "the main menu is shown again");
        assertTrue(output.endsWith("Bye.\n"), output);
        RecordingLog.Entry error = logged("unexpected");
        assertEquals("inventory.view", error.context().get("op"));
        assertEquals("menu", error.context().get("outcome"));
    }

    @Test
    void unreadableInput_endsTheSessionWithAnUnexpectedError() {
        InputStream broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("disk on fire");
            }
        };
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        ConsoleIo io = new ConsoleIo(broken, new PrintStream(captured, true), null);

        new ConsoleApp(io, itemService, rentalService, authService, listingService, log).run();

        assertTrue(captured.toString().contains("Unexpected error. Details are in the log."), captured.toString());
        RecordingLog.Entry error = logged("unexpected");
        assertEquals("session", error.context().get("op"));
        assertEquals("exit", error.context().get("outcome"));
    }

    @Test
    void databaseFailure_isShownAndTheProgramContinues() {
        User bob = register("bob");
        db.execute("DROP TABLE rentals");
        log.entries().clear();

        String output = runAs(bob, "4", "5");

        assertTrue(output.contains("Database error: "), output);
        assertEquals(2, count(output, MAIN_MENU), "back in the main menu after the failure");
        assertTrue(output.endsWith("Bye.\n"), output);
        RecordingLog.Entry error = logged("db.query");
        assertEquals("ERROR", error.level());
        assertEquals("rental.return", error.context().get("op"));
        assertEquals("database_error", error.context().get("error"));
        assertEquals("menu", error.context().get("outcome"));
    }

    // ================= 1. List an item =================

    @Test
    void listItem_savesItemOfTheLoggedInUser() {
        User bob = register("bob");
        log.entries().clear();

        String output = runAs(bob, "1", "Drill", "Cordless", "4.5", "5");

        assertTrue(output.contains("=== List an item ===\nName: Description (may be empty): Cost per day: Item listed: Drill, 4.50 per day.\n"), output);
        assertEquals(1, db.count("SELECT COUNT(*) FROM listed_items"));
        assertEquals(String.valueOf(bob.id()), db.text("SELECT owner_id FROM listed_items"));
        assertEquals("available", db.text("SELECT status FROM listed_items"));
        assertEquals("450", db.text("SELECT cost_per_day FROM listed_items"));
        assertEquals("Cordless", db.text("SELECT description FROM listed_items"));
        assertEquals("INFO", logged("item.listed").level());
    }

    @Test
    void listItem_wholeCostIsShownWithoutDecimals_andDescriptionMayBeEmpty() {
        User bob = register("bob");

        String output = runAs(bob, "1", "Drill", "", "3", "5");

        assertTrue(output.contains("Item listed: Drill, 3 per day.\n"), output);
        assertEquals("", db.text("SELECT description FROM listed_items"));
    }

    @Test
    void listItem_nonNumericCostIsAskedAgain() {
        User bob = register("bob");

        String output = runAs(bob, "1", "Drill", "", "abc", "3,5", "5");

        assertTrue(output.contains("Not a number: 'abc'. Example: 12.50\n"), output);
        assertTrue(output.contains("Item listed: Drill, 3.50 per day.\n"), output);
    }

    @Test
    void listItem_negativeCost_isRejectedAndNothingIsSaved() {
        User bob = register("bob");
        log.entries().clear();

        String output = runAs(bob, "1", "Drill", "", "-5", "5");

        assertTrue(output.contains("Cannot do that: Cost per day must not be negative.\n"), output);
        assertEquals(2, count(output, MAIN_MENU), "the program returns to the main menu");
        assertEquals(0, db.count("SELECT COUNT(*) FROM listed_items"));
        RecordingLog.Entry warning = logged("validation.failed");
        assertEquals("WARN", warning.level());
        assertEquals("Item", warning.context().get("entity"));
        assertEquals("cost", warning.context().get("field"));
        assertEquals("negative", warning.context().get("reason"));
        assertEquals("item.list", warning.context().get("op"));
        assertEquals("menu", warning.context().get("outcome"));
        assertEquals(0, log.byEvent("item.listed").size());
    }

    @Test
    void listItem_blankName_isRejected() {
        User bob = register("bob");

        String output = runAs(bob, "1", "   ", "text", "3", "5");

        assertTrue(output.contains("Cannot do that: Item name must not be empty.\n"), output);
        assertEquals(0, db.count("SELECT COUNT(*) FROM listed_items"));
        assertEquals("name", logged("validation.failed").context().get("field"));
    }

    // ================= 2. View my inventory =================

    @Test
    void inventory_empty() {
        User bob = register("bob");

        String output = runAs(bob, "2", "5");

        assertTrue(output.contains("You have no items yet.\n"), output);
        assertEquals(2, count(output, MAIN_MENU));
    }

    @Test
    void inventory_showsOnlyOwnItemsWithTheirStatus() {
        User bob = register("bob");
        User carl = register("carl");
        addItem(bob, "Drill", "4", ItemStatus.AVAILABLE);
        addItem(bob, "Tent", "6", ItemStatus.UNLISTED);
        addItem(carl, "Ladder", "5", ItemStatus.AVAILABLE);

        String output = runAs(bob, "2", "3", "5");

        String text = squash(output);
        assertTrue(text.contains("=== My inventory ===\n1) Drill available\n2) Tent unlisted\n3) Back to menu\n"), output);
        assertFalse(output.contains("Ladder"), "other users' items are not in my inventory");
    }

    @Test
    void inventory_cardShowsTheItemAndOffersDelistForAnAvailableItem() {
        User bob = register("bob");
        items.create(bob.id(), "Drill", "Cordless", new BigDecimal("4.50"), ItemStatus.AVAILABLE);

        String output = runAs(bob, "2", "1", "2", "2", "5");

        String text = squash(output);
        assertTrue(text.contains("=== Drill ===\ndescription Cordless\ncost per day 4.50\nstatus available\nowner bob\nlisted "), output);
        assertTrue(output.contains("1) Delist\n2) Back to list\n"), output);
        assertFalse(output.contains("Relist"), output);
    }

    @Test
    void inventory_cardShowsADashForAnEmptyDescription() {
        User bob = register("bob");
        addItem(bob, "Drill", "4", ItemStatus.AVAILABLE);

        String output = runAs(bob, "2", "1", "2", "2", "5");

        assertTrue(squash(output).contains("description -\n"), output);
    }

    @Test
    void inventory_delistThenRelist_followsTheStateMachineAndRedrawsTheCard() {
        User bob = register("bob");
        Item drill = addItem(bob, "Drill", "4", ItemStatus.AVAILABLE);

        // open the card, Delist, Relist, Back to list, Back to menu, Exit
        String output = runAs(bob, "2", "1", "1", "1", "2", "2", "5");

        assertTrue(output.contains("'Drill' is now unlisted.\n"), output);
        assertTrue(output.contains("'Drill' is now available.\n"), output);
        assertTrue(output.contains("1) Relist\n2) Back to list\n"), "while unlisted the card offers Relist: " + output);
        assertEquals(ItemStatus.AVAILABLE, items.findById(drill.id()).orElseThrow().status());
    }

    @Test
    void inventory_relistIsRefusedWhileTheItemIsStillRented() {
        User bob = register("bob");
        User carl = register("carl");
        Item tent = addItem(bob, "Tent", "6", ItemStatus.AVAILABLE);
        rentalService.rentItem(carl, new NewRental(tent.id(), 2));
        itemService.delist(bob, tent.id()); // delisted while rented: allowed
        log.entries().clear();

        // open the card, Relist (refused), Back to list, Back to menu, Exit
        String output = runAs(bob, "2", "1", "1", "2", "2", "5");

        assertTrue(output.contains("Cannot do that: Item 'Tent' is still rented out. Confirm the return first.\n"), output);
        assertEquals(ItemStatus.UNLISTED, items.findById(tent.id()).orElseThrow().status());
        RecordingLog.Entry warning = logged("rule.violated");
        assertEquals("item.relist", warning.context().get("op"));
        assertEquals("still_rented", warning.context().get("reason"));
        assertEquals("card", warning.context().get("outcome"));
    }

    // ================= 3. Browse listings =================

    @Test
    void browse_withoutOffersOfOtherUsers() {
        User bob = register("bob");
        addItem(bob, "Own drill", "4", ItemStatus.AVAILABLE);

        String output = runAs(bob, "3", "5");

        assertTrue(output.contains("There are no listings from other users right now.\n"), output);
        assertFalse(output.contains("Own drill"), output);
    }

    @Test
    void browse_showsNameCostAndOwner_ofAvailableItemsOfOthersOnly() {
        User liisa = register("liisa");
        User meelis = register("meelis");
        addItem(meelis, "Pressure washer", "8", ItemStatus.AVAILABLE);
        addItem(meelis, "Tent", "5.5", ItemStatus.AVAILABLE);
        addItem(meelis, "Circular saw", "5", ItemStatus.RENTED);
        addItem(meelis, "Old ladder", "5", ItemStatus.UNLISTED);
        addItem(liisa, "Own drill", "4", ItemStatus.AVAILABLE);

        String output = runAs(liisa, "3", "3", "5");

        String text = squash(output);
        assertTrue(text.contains("=== Listings ===\n1) Pressure washer 8/day meelis\n2) Tent 5.50/day meelis\n3) Back to menu\n"), output);
        assertFalse(output.contains("Circular saw"), "rented items are not offered");
        assertFalse(output.contains("Old ladder"), "unlisted items are not offered");
        assertFalse(output.contains("Own drill"), "own items are not offered");
        assertFalse(output.contains("Next page"), output);
        assertFalse(output.contains("Previous page"), output);
    }

    @Test
    void browse_pagesByFive_withNextAndPreviousOnlyWhereTheyExist() {
        User liisa = register("liisa");
        User meelis = register("meelis");
        for (int i = 1; i <= 6; i++) {
            addItem(meelis, "Item " + i, "5", ItemStatus.AVAILABLE);
        }

        // page 1 -> Next page (6) -> page 2 -> Back to menu (3) -> Exit
        String output = runAs(liisa, "3", "6", "3", "5");

        String[] pages = squash(output).split("=== Listings ===\n");
        assertEquals(3, pages.length, output);
        String first = pages[1];
        String second = pages[2];
        assertTrue(first.contains("1) Item 1 5/day meelis\n"), first);
        assertTrue(first.contains("5) Item 5 5/day meelis\n6) Next page\n7) Back to menu\n"), first);
        assertFalse(first.contains("Item 6"), first);
        assertFalse(first.contains("Previous page"), "there is no previous page on the first page: " + first);
        assertTrue(second.startsWith("1) Item 6 5/day meelis\n2) Previous page\n3) Back to menu\n"), second);
        assertFalse(second.contains("Next page"), "there is no next page on the last page: " + second);
    }

    @Test
    void browse_previousPageGoesBack() {
        User liisa = register("liisa");
        User meelis = register("meelis");
        for (int i = 1; i <= 6; i++) {
            addItem(meelis, "Item " + i, "5", ItemStatus.AVAILABLE);
        }

        // Next page (6), Previous page (2), Back to menu (7), Exit
        String output = runAs(liisa, "3", "6", "2", "7", "5");

        assertEquals(3, count(output, "=== Listings ==="), output);
        assertEquals(2, count(output, "Item 1 "), "the first page is shown twice");
    }

    @Test
    void browse_cardOfAListingShowsTheOwnerAndOffersRent() {
        User liisa = register("liisa");
        User meelis = register("meelis");
        items.create(meelis.id(), "Tent", "4-person", new BigDecimal("6"), ItemStatus.AVAILABLE);

        // open the card, Back to list, Back to menu, Exit
        String output = runAs(liisa, "3", "1", "2", "2", "5");

        assertTrue(squash(output).contains("=== Tent ===\ndescription 4-person\ncost per day 6.00\nstatus available\nowner meelis\nlisted "), output);
        assertTrue(output.contains("1) Rent\n2) Back to list\n"), output);
    }

    // ================= 4. Renting =================

    @Test
    void rent_recordsTheRentalForTheLoggedInUserAndMarksTheItemRented() {
        User liisa = register("liisa");
        User meelis = register("meelis");
        Item tent = addItem(meelis, "Tent", "6", ItemStatus.AVAILABLE);
        log.entries().clear();

        // open the card, Rent, 3 days; the list is reloaded (empty now), Exit
        String output = runAs(liisa, "3", "1", "1", "3", "5");

        String end = time(daysLater(NOW, 3));
        assertTrue(output.contains("Days (1-365): You rented 'Tent' from meelis until " + end + ". Total: 18\n"), output);
        assertTrue(output.contains("There are no listings from other users right now.\n"), "the rented item is no longer offered: " + output);
        assertEquals("rented", db.text("SELECT status FROM listed_items WHERE item_id = " + tent.id()));
        assertEquals(String.valueOf(liisa.id()), db.text("SELECT renter_id FROM rentals"));
        assertEquals(1, db.count("SELECT COUNT(*) FROM rentals WHERE status = 'active'"));
        RecordingLog.Entry created = logged("rental.created");
        assertEquals("INFO", created.level());
        assertEquals(tent.id(), created.context().get("item_id"));
        assertEquals(liisa.id(), created.context().get("renter_id"));
    }

    @Test
    void rent_zeroDays_isRejectedTheCardStaysAndNothingIsRecorded() {
        User liisa = register("liisa");
        User meelis = register("meelis");
        Item tent = addItem(meelis, "Tent", "6", ItemStatus.AVAILABLE);
        log.entries().clear();

        // open the card, Rent, 0 days (rejected, the card is shown again), Back to list, Back to menu, Exit
        String output = runAs(liisa, "3", "1", "1", "0", "2", "2", "5");

        assertTrue(output.contains("Cannot do that: Rental period must be at least 1 day.\n"), output);
        assertEquals(2, count(output, "=== Tent ==="), "the card is shown again after the rejection");
        assertEquals(0, db.count("SELECT COUNT(*) FROM rentals"));
        assertEquals(ItemStatus.AVAILABLE, items.findById(tent.id()).orElseThrow().status());
        RecordingLog.Entry warning = logged("validation.failed");
        assertEquals("Rental", warning.context().get("entity"));
        assertEquals("days", warning.context().get("field"));
        assertEquals("not_positive", warning.context().get("reason"));
        assertEquals("rental.create", warning.context().get("op"));
        assertEquals("card", warning.context().get("outcome"));
    }

    @Test
    void rent_negativeAndTooManyDays_areRejected() {
        User liisa = register("liisa");
        User meelis = register("meelis");
        addItem(meelis, "Tent", "6", ItemStatus.AVAILABLE);

        String output = runAs(liisa, "3", "1", "1", "-2", "1", "366", "2", "2", "5");

        assertTrue(output.contains("Cannot do that: Rental period must be at least 1 day.\n"), output);
        assertTrue(output.contains("Cannot do that: Rental period must be at most 365 days.\n"), output);
        assertEquals(0, db.count("SELECT COUNT(*) FROM rentals"));
        assertEquals(2, log.byEvent("validation.failed").size());
    }

    @Test
    void rent_daysThatAreNotANumberAreAskedAgain() {
        User liisa = register("liisa");
        User meelis = register("meelis");
        addItem(meelis, "Tent", "6", ItemStatus.AVAILABLE);

        String output = runAs(liisa, "3", "1", "1", "abc", "2", "5");

        assertTrue(output.contains("Not a whole number: 'abc'.\n"), output);
        assertTrue(output.contains("You rented 'Tent' from meelis"), output);
    }

    @Test
    void rent_anItemTakenByAnotherUserMeanwhile_isRefusedAndTheCardShowsTheRealState() {
        User liisa = register("liisa");
        User meelis = register("meelis");
        User carl = register("carl");
        Item tent = addItem(meelis, "Tent", "6", ItemStatus.AVAILABLE);
        // carl rents the item after liisa has opened the card and before her request reaches the service
        RentalService racing = new RentalService(transactions, users, items, rentals, clock, new RentalValidator(), log) {
            @Override
            public Rental rentItem(User renter, NewRental request) {
                rentalService.rentItem(carl, request);
                return super.rentItem(renter, request);
            }
        };
        log.entries().clear();
        ScriptedConsole console = new ScriptedConsole(loginAs(liisa, "3", "1", "1", "2", "1", "5"));

        new ConsoleApp(console.io(), itemService, racing, authService, listingService, log).run();

        String output = console.output();
        assertTrue(output.contains("Cannot do that: Item 'Tent' is not available for rent right now.\n"), output);
        assertTrue(squash(output).contains("status rented\n"), "the card is redrawn with the actual status: " + output);
        assertTrue(output.contains("1) Back to list\n"), "a rented item cannot be rented again: " + output);
        assertEquals(String.valueOf(carl.id()), db.text("SELECT renter_id FROM rentals WHERE item_id = " + tent.id()));
        assertEquals(1, db.count("SELECT COUNT(*) FROM rentals"), "only one rental exists");
        RecordingLog.Entry warning = logged("rule.violated");
        assertEquals("rental.create", warning.context().get("op"));
        assertEquals("not_available", warning.context().get("reason"));
        assertEquals("card", warning.context().get("outcome"));
    }

    // ================= 5. Confirm a return =================

    @Test
    void confirmReturn_withoutActiveRentals() {
        User bob = register("bob");

        String output = runAs(bob, "4", "5");

        assertTrue(output.contains("You have no active rentals.\n"), output);
    }

    @Test
    void confirmReturn_listsRentalsOfMyItemsAndClosesTheSelectedOne() {
        User meelis = register("meelis");
        User liisa = register("liisa");
        Item tent = addItem(meelis, "Tent", "6", ItemStatus.AVAILABLE);
        Rental rental = rentalService.rentItem(liisa, new NewRental(tent.id(), 3));
        log.entries().clear();

        // open the rental, Confirm return; the list is reloaded (empty now), Exit
        String output = runAs(meelis, "4", "1", "1", "5");

        String text = squash(output);
        assertTrue(text.contains("=== Confirm a return ===\n1) Tent renter liisa\n2) Back to menu\n"), output);
        assertTrue(text.contains("=== Tent ===\nrenter liisa\nstart " + time(NOW) + "\nend " + time(daysLater(NOW, 3)) + "\nstatus active\n"), output);
        assertTrue(output.contains("1) Confirm return\n2) Back to list\n"), output);
        assertTrue(output.contains("Return confirmed at " + time(NOW) + ".\n"), output);
        assertTrue(output.contains("You have no active rentals.\n"), output);
        assertEquals("closed", db.text("SELECT status FROM rentals WHERE rental_id = " + rental.id()));
        assertEquals("available", db.text("SELECT status FROM listed_items WHERE item_id = " + tent.id()));
        RecordingLog.Entry returned = logged("rental.returned");
        assertEquals("INFO", returned.level());
        assertEquals(rental.id(), returned.context().get("rental_id"));
        assertEquals(false, returned.context().get("late"));
    }

    @Test
    void confirmReturn_afterTheEndDate_saysThatItWasLate() {
        User meelis = register("meelis");
        User liisa = register("liisa");
        Item tent = addItem(meelis, "Tent", "6", ItemStatus.AVAILABLE);
        rentalService.rentItem(liisa, new NewRental(tent.id(), 1));
        Instant returnTime = NOW.plus(Duration.ofDays(5));
        clock.set(returnTime);
        log.entries().clear();

        String output = runAs(meelis, "4", "1", "1", "5");

        assertTrue(output.contains("Return confirmed at " + time(returnTime) + " (returned late).\n"), output);
        assertEquals(true, logged("rental.returned").context().get("late"));
    }

    @Test
    void confirmReturn_backToListChangesNothing() {
        User meelis = register("meelis");
        User liisa = register("liisa");
        Item tent = addItem(meelis, "Tent", "6", ItemStatus.AVAILABLE);
        rentalService.rentItem(liisa, new NewRental(tent.id(), 3));
        log.entries().clear();

        // open the rental, Back to list, Back to menu, Exit
        String output = runAs(meelis, "4", "1", "2", "2", "5");

        assertFalse(output.contains("Return confirmed"), output);
        assertEquals(1, db.count("SELECT COUNT(*) FROM rentals WHERE status = 'active'"));
        assertEquals(0, log.byEvent("rental.returned").size());
    }

    @Test
    void confirmReturn_doesNotShowRentalsOfOtherOwnersItems() {
        User meelis = register("meelis");
        User liisa = register("liisa");
        User carl = register("carl");
        Item tent = addItem(meelis, "Tent", "6", ItemStatus.AVAILABLE);
        rentalService.rentItem(liisa, new NewRental(tent.id(), 3));

        String output = runAs(carl, "4", "5");

        assertTrue(output.contains("You have no active rentals.\n"), output);
        assertFalse(output.contains("Tent"), output);
    }

    @Test
    void confirmReturn_aRentalClosedMeanwhileIsReportedAndTheListContinues() {
        User meelis = register("meelis");
        User liisa = register("liisa");
        Item tent = addItem(meelis, "Tent", "6", ItemStatus.AVAILABLE);
        Rental rental = rentalService.rentItem(liisa, new NewRental(tent.id(), 3));
        itemService.delist(meelis, tent.id()); // an unlisted item stays unlisted after the return, so the second attempt reaches the "closed" check
        // the rental is closed after the owner has opened its card and before the confirmation arrives
        RentalService racing = new RentalService(transactions, users, items, rentals, clock, new RentalValidator(), log) {
            @Override
            public Rental confirmReturn(User owner, long rentalId) {
                rentalService.confirmReturn(owner, rentalId);
                return super.confirmReturn(owner, rentalId);
            }
        };
        log.entries().clear();
        ScriptedConsole console = new ScriptedConsole(loginAs(meelis, "4", "1", "1", "5"));

        new ConsoleApp(console.io(), itemService, racing, authService, listingService, log).run();

        String output = console.output();
        assertTrue(output.contains("Cannot do that: Rental " + rental.id() + " is already closed.\n"), output);
        assertTrue(output.contains("You have no active rentals.\n"), "the list is reloaded: " + output);
        RecordingLog.Entry warning = logged("rule.violated");
        assertEquals("rental.return", warning.context().get("op"));
        assertEquals("already_closed", warning.context().get("reason"));
        assertEquals("list", warning.context().get("outcome"));
    }

    // ================= helpers =================

    private static int count(String text, String part) {
        int count = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + part.length())) {
            count++;
        }
        return count;
    }
}
