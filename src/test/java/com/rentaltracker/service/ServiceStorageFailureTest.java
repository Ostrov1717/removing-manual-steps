package com.rentaltracker.service;

import com.rentaltracker.common.PageRequest;
import com.rentaltracker.domain.*;
import com.rentaltracker.logging.EventLog;
import com.rentaltracker.repository.ItemRepository;
import com.rentaltracker.repository.RentalRepository;
import com.rentaltracker.repository.Transactions;
import com.rentaltracker.repository.UserRepository;
import com.rentaltracker.repository.exception.RepositoryException;
import com.rentaltracker.security.PasswordHasher;
import com.rentaltracker.support.TestDb;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

// Checks that every public service method that reaches the database
// reports a database failure as StorageException
class ServiceStorageFailureTest {

    @TempDir
    Path dir;

    private AuthService authService;
    private ItemService itemService;
    private RentalService rentalService;
    private final User owner = new User(1, "liisa", Instant.EPOCH);
    private final User renter = new User(2, "boris", Instant.EPOCH);

    @BeforeEach
    void setUp() {
        TestDb db = new TestDb(dir);
        db.execute("DROP TABLE rentals");
        db.execute("DROP TABLE listed_items");
        db.execute("DROP TABLE users");
        Transactions transactions = new Transactions(db.database());
        UserRepository users = new UserRepository(db.database());
        ItemRepository items = new ItemRepository(db.database());
        RentalRepository rentals = new RentalRepository(db.database());
        UserValidator userValidator = new UserValidator();
        PasswordHasher fastHasher = new PasswordHasher() {
            @Override
            public String hash(String password) {
                return "hashed:" + password;
            }

            @Override
            public boolean matches(String password, String hash) {
                return hash.equals("hashed:" + password);
            }
        };
        authService = new AuthService(transactions, users, fastHasher,
                userValidator, new CredentialsValidator(), EventLog.NOOP);
        itemService = new ItemService(transactions, items, rentals, new ItemValidator(), EventLog.NOOP);
        rentalService = new RentalService(transactions, users, items, rentals, Clock.systemUTC(),
                new RentalValidator(), EventLog.NOOP);
    }

    private static void assertStorageFailure(Runnable action) {
        StorageException e = assertThrows(StorageException.class, action::run);

        assertInstanceOf(RepositoryException.class, e.getCause());
        assertFalse(e.getMessage().isBlank());
        assertTrue(e.getMessage().equals(e.getCause().getMessage()), "the message of the cause is kept");
    }

    @Test
    void authService() {
        assertStorageFailure(() -> authService.register(new NewUser("anna", "secret123")));
        assertStorageFailure(() -> authService.login(new Credentials("anna", "secret123")));
    }

    @Test
    void itemService_writes() {
        assertStorageFailure(() -> itemService.listItem(owner, new NewItem("Drill", "", BigDecimal.ONE)));
        assertStorageFailure(() -> itemService.delist(owner, 1));
        assertStorageFailure(() -> itemService.relist(owner, 1));
    }

    @Test
    void itemService_reads() {
        assertStorageFailure(() -> itemService.myItems(owner, new PageRequest(1)));
        assertStorageFailure(() -> itemService.getById(1));
    }

    @Test
    void rentalService() {
        assertStorageFailure(() -> rentalService.rentItem(owner, new NewRental(1, 2)));
        assertStorageFailure(() -> rentalService.confirmReturn(owner, 1));
        assertStorageFailure(() -> rentalService.activeRentals(owner, new PageRequest(1)));
    }

    @Test
    void mistakesOfTheUser_areStillBusinessErrorsEvenWhenTheDatabaseIsBroken() {
        // these are detected before the database is touched, so they must not be masked as storage failures
        assertThrows(ValidationException.class, () -> itemService.listItem(owner, new NewItem("   ", "", BigDecimal.ONE)));
        assertThrows(ValidationException.class, () -> rentalService.rentItem(renter, new NewRental(1, 0)));
        assertThrows(ValidationException.class, () -> authService.register(new NewUser("  ", "secret123")));
        assertThrows(ValidationException.class, () -> authService.login(new Credentials("  ", "secret123")));
    }
}
