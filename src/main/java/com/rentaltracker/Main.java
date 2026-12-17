package com.rentaltracker;

import com.rentaltracker.infrastracture.Database;
import com.rentaltracker.infrastracture.DatabaseUnavailableException;
import com.rentaltracker.infrastracture.SampleData;
import com.rentaltracker.infrastracture.SampleDataException;
import com.rentaltracker.logging.JavaUtilLoggingEventLog;
import com.rentaltracker.repository.ItemRepository;
import com.rentaltracker.repository.RentalRepository;
import com.rentaltracker.repository.Transactions;
import com.rentaltracker.repository.UserRepository;
import com.rentaltracker.security.BcryptPasswordHasher;
import com.rentaltracker.service.*;
import com.rentaltracker.transport.ConsoleApp;
import com.rentaltracker.transport.ConsoleIo;

import java.nio.file.Path;
import java.time.Clock;
import java.util.logging.Level;

public class Main {

    static final String DEFAULT_DB_PATH = "rental-tracker.db";
    private static final String USAGE = "Usage: java -jar target/rentaltracker.jar [database file] [--sample-data]";
    private static final String LOG_FILE_NAME = "app.log";
    private static final Level CONSOLE_LOG_LEVEL = Level.INFO;

    public static void main(String[] args) {
        System.exit(run(args));
    }

    public static int run(String[] args) {
        String path = System.getenv().getOrDefault("DB_PATH", DEFAULT_DB_PATH);
        boolean loadSampleData = false;
        for (String arg : args) {
            if (arg.equals("--sample-data")) {
                loadSampleData = true;
            } else if (arg.startsWith("--")) {
                System.err.println("Unknown option: " + arg);
                System.err.println(USAGE);
                return 2;
            } else {
                path = arg;
            }
        }
        String logPath = System.getenv("LOG_PATH");

        Path logFile = logPath != null
                ? Path.of(logPath).toAbsolutePath()
                : Path.of(path).toAbsolutePath().resolveSibling(LOG_FILE_NAME);

        try (JavaUtilLoggingEventLog log = JavaUtilLoggingEventLog.forFile(logFile, CONSOLE_LOG_LEVEL)) {
            return start(path, loadSampleData, log);
        }
    }

    private static int start(String path, boolean loadSampleData, JavaUtilLoggingEventLog log) {
        log.info("app.started", "db", path);
        boolean databaseOpened = false;
        try {
            Database database = new Database(path);// creates a database file and schema if necessary
            database.initSchema();
            log.info("db.opened", "path", path);
            databaseOpened = true;

            if (loadSampleData) {
                SampleData.load(database);
                System.out.println("Sample data loaded into " + path + ".");
            }

            ItemRepository items = new ItemRepository(database);
            RentalRepository rentals = new RentalRepository(database);
            UserRepository users = new UserRepository(database);
            Transactions transactions = new Transactions(database);

            UserValidator userValidator = new UserValidator();
            ItemValidator itemValidator = new ItemValidator();
            RentalValidator rentalValidator = new RentalValidator();
            CredentialsValidator credentialsValidator = new CredentialsValidator();

            ItemService itemService = new ItemService(transactions, items, rentals, itemValidator, log);
            RentalService rentalService = new RentalService(transactions, users, items, rentals, Clock.systemUTC(), rentalValidator, log);
            AuthService authService = new AuthService(transactions, users, new BcryptPasswordHasher(), userValidator, credentialsValidator, log);
            ListingService listingService = new ListingService(items);

            new ConsoleApp(new ConsoleIo(), itemService, rentalService, authService, listingService, log).run();
            return 0;

        } catch (DatabaseUnavailableException e) {
            log.error(databaseOpened ? "db.unavailable" : "db.open_failed", e, "path", path);
            System.err.println("Fatal error: " + e.getMessage());
            if (e.getCause() != null) {
                System.err.println("Reason: " + e.getCause().getMessage());
            }
            return 1;
        } catch (SampleDataException e) {
            log.error("sample_data.failed", e, "path", path);
            System.err.println("Error: " + e.getMessage());
            return 1;
        } catch (RuntimeException e) {
            log.error("unexpected", e, "op", "startup");
            System.err.println("Fatal error: unexpected failure, see the log for details.");
            return 1;
        } finally {
            if (databaseOpened) {
                log.info("db.closed", "path", path);
            }
            log.info("app.stopped");
        }
    }
}
