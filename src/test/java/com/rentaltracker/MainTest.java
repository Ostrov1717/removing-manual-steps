package com.rentaltracker;

import com.rentaltracker.support.TestDb;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class MainTest {

    @TempDir
    Path dir;

    private final InputStream originalIn = System.in;
    private final PrintStream originalOut = System.out;
    private final PrintStream originalErr = System.err;
    private ByteArrayOutputStream out;
    private ByteArrayOutputStream err;

    @BeforeEach
    void redirectStreams() {
        out = new ByteArrayOutputStream();
        err = new ByteArrayOutputStream();
        System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
        typed(""); // by default the input ends at once
    }

    @AfterEach
    void restoreStreams() {
        System.setIn(originalIn);
        System.setOut(originalOut);
        System.setErr(originalErr);
    }

    private void typed(String text) {
        System.setIn(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    private String stdout() {
        return out.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private String stderr() {
        return err.toString(StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private String logFile() throws IOException {
        return Files.readString(dir.resolve("app.log")).replace("\r\n", "\n");
    }

    private Path dbPath() {
        return dir.resolve("test.db");
    }

    @Test
    void defaultDatabaseFileIsInTheCurrentDirectory() {
        assertEquals("rental-tracker.db", Main.DEFAULT_DB_PATH);
    }

    @Test
    void unknownOption_isRejectedWithUsageAndExitCode2_andNothingIsCreated() {
        int code = Main.run(new String[]{"--bogus", dbPath().toString()});

        assertEquals(2, code);
        assertTrue(stderr().contains("Unknown option: --bogus\n"), stderr());
        assertTrue(stderr().contains("Usage: java -jar target/rentaltracker.jar [database file] [--sample-data]\n"), stderr());
        assertEquals("", stdout());
        assertFalse(Files.exists(dbPath()), "the database file must not be created");
        assertFalse(Files.exists(dir.resolve("app.log")), "the log file must not be created");
    }

    @Test
    void startAndEndOfInput_exitCode0_createsSchemaAndLogsTheLifecycleInOrder() throws IOException {
        int code = Main.run(new String[]{dbPath().toString()});

        assertEquals(0, code, stderr());
        assertTrue(stdout().contains("=== Rental tracker ===\nDo you have an account?"), stdout());
        assertTrue(stdout().endsWith("Input closed. Bye.\n"), stdout());
        assertEquals(0, new TestDb(dir).count("SELECT COUNT(*) FROM users"), "the schema exists and is empty");

        String log = logFile();
        int started = log.indexOf("| app.started");
        int opened = log.indexOf("| db.opened");
        int input = log.indexOf("| input.closed");
        int closed = log.indexOf("| db.closed");
        int stopped = log.indexOf("| app.stopped");
        assertTrue(started >= 0 && started < opened && opened < input && input < closed && closed < stopped,
                "lifecycle events in the wrong order or missing:\n" + log);
        assertFalse(log.contains("| ERROR"), log);
    }

    @Test
    void theLogFileIsCreatedNextToTheDatabaseFile_andIsAppendedToOnTheNextRun() throws IOException {
        Main.run(new String[]{dbPath().toString()});
        typed("");
        Main.run(new String[]{dbPath().toString()});

        String log = logFile();
        assertEquals(2, log.split("\\| app.started", -1).length - 1, log);
        assertEquals(2, log.split("\\| app.stopped", -1).length - 1, log);
    }

    @Test
    void sampleDataOption_loadsTheDataAndAnnouncesIt() {
        int code = Main.run(new String[]{dbPath().toString(), "--sample-data"});

        assertEquals(0, code, stderr());
        assertTrue(stdout().contains("Sample data loaded into " + dbPath() + ".\n"), stdout());
        TestDb db = new TestDb(dir);
        assertEquals(4, db.count("SELECT COUNT(*) FROM users"));
        assertEquals(14, db.count("SELECT COUNT(*) FROM listed_items"));
        assertEquals(7, db.count("SELECT COUNT(*) FROM rentals"));
    }

    @Test
    void optionsMayComeBeforeThePath() {
        int code = Main.run(new String[]{"--sample-data", dbPath().toString()});

        assertEquals(0, code, stderr());
        assertEquals(4, new TestDb(dir).count("SELECT COUNT(*) FROM users"));
    }

    @Test
    void sampleDataIntoANonEmptyDatabase_isRefusedWithExitCode1() throws IOException {
        assertEquals(0, Main.run(new String[]{dbPath().toString(), "--sample-data"}));
        typed("");

        int code = Main.run(new String[]{dbPath().toString(), "--sample-data"});

        assertEquals(1, code);
        assertTrue(stderr().contains("Error: "), stderr());
        String log = logFile();
        assertTrue(log.contains("| ERROR | sample_data.failed"), log);
        assertTrue(log.contains("| db.closed"), "the database is reported closed also after a failure:\n" + log);
        assertEquals(4, new TestDb(dir).count("SELECT COUNT(*) FROM users"), "the data of the first load is untouched");
    }

    @Test
    void unreachableDatabase_exitCode1_withMessageAndReason() throws IOException {
        Path missingDirectory = dir.resolve("no-such-dir").resolve("x.db");

        int code = Main.run(new String[]{missingDirectory.toString()});

        assertEquals(1, code);
        assertTrue(stderr().contains("Fatal error: "), stderr());
        assertTrue(stderr().contains("Reason: "), "the cause of the failure is shown:\n" + stderr());
        assertEquals("", stdout(), "nothing is shown at the menu level");
        assertFalse(Files.exists(missingDirectory.getParent()), "the directory is not created");
    }

    @Test
    void aWholeSession_registerListAndExit() {
        typed(String.join("\n", "2", "bob", "secret1", "1", "Drill", "Cordless", "4.5", "5") + "\n");

        int code = Main.run(new String[]{dbPath().toString()});

        assertEquals(0, code, stderr());
        assertTrue(stdout().contains("Welcome, bob! Your account has been created."), stdout());
        assertTrue(stdout().contains("Item listed: Drill, 4.50 per day."), stdout());
        assertTrue(stdout().endsWith("Bye.\n"), stdout());
        TestDb db = new TestDb(dir);
        assertTrue(db.text("SELECT password FROM users WHERE username = 'bob'").startsWith("$2"),
                "the real bcrypt hasher is wired in");
        assertEquals(1, db.count("SELECT COUNT(*) FROM listed_items WHERE item_name = 'Drill'"));
    }
}
