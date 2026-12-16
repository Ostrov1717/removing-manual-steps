package com.rentaltracker.logging;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;

import static org.junit.jupiter.api.Assertions.*;

class JavaUtilLoggingEventLogTest {

    private static final String LINE_START = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z \\| ";

    private static Path tempDir() throws IOException {
        return Files.createTempDirectory("rental-log-test");
    }

    private static List<String> readLines(Path file) throws IOException {
        return Files.readAllLines(file, StandardCharsets.UTF_8);
    }

    @Test
    void infoRecordGoesToFileInTheAgreedFormat() throws IOException {
        Path file = tempDir().resolve("app.log");
        try (JavaUtilLoggingEventLog log = JavaUtilLoggingEventLog.forFile(file, Level.OFF)) {
            log.info("rental.created", "rental_id", 42, "item_id", 7, "renter_id", 3);
        }

        List<String> lines = readLines(file);
        assertEquals(1, lines.size());
        assertTrue(lines.getFirst().matches(LINE_START + "INFO \\| rental.created \\| rental_id=42 item_id=7 renter_id=3"),
                lines.getFirst());
    }

    @Test
    void warnAndErrorUseTheirOwnLevels() throws IOException {
        Path file = tempDir().resolve("app.log");
        try (JavaUtilLoggingEventLog log = JavaUtilLoggingEventLog.forFile(file, Level.OFF)) {
            log.warn("validation.failed", "entity", "Item", "field", "cost", "reason", "negative");
            log.error("db.query", null, "op", "rental.create", "error", "constraint_violation");
        }

        List<String> lines = readLines(file);
        assertTrue(lines.get(0).matches(LINE_START + "WARN \\| validation.failed \\| entity=Item field=cost reason=negative"),
                lines.get(0));
        assertTrue(lines.get(1).matches(LINE_START + "ERROR \\| db.query \\| op=rental.create error=constraint_violation"),
                lines.get(1));
    }

    @Test
    void errorWithCauseAddsExceptionClassAndDetailAndStackTraceInFile() throws IOException {
        Path file = tempDir().resolve("app.log");
        try (JavaUtilLoggingEventLog log = JavaUtilLoggingEventLog.forFile(file, Level.OFF)){
            log.error("unexpected", new IllegalStateException("boom"), "op", "item.list");
        }

        List<String> lines = readLines(file);
        assertTrue(lines.get(0).matches(
                        LINE_START + "ERROR \\| unexpected \\| op=item.list exception=IllegalStateException detail=boom"),
                lines.get(0));
        assertTrue(lines.size() > 1 && lines.get(1).startsWith("java.lang.IllegalStateException: boom"));
    }

    @Test
    void fileIsAppendedToAcrossRuns() throws IOException {
        Path file = tempDir().resolve("app.log");
        try (JavaUtilLoggingEventLog log = JavaUtilLoggingEventLog.forFile(file, Level.OFF)) {
            log.info("app.started");
        }
        try (JavaUtilLoggingEventLog log = JavaUtilLoggingEventLog.forFile(file, Level.OFF)) {
            log.info("app.started");
        }

        assertEquals(2, readLines(file).size());
    }

    @Test
    void unavailableFileDoesNotStopTheApplication() throws IOException {
        Path directoryInsteadOfFile = tempDir(); // cannot be opened as a file

        JavaUtilLoggingEventLog log = assertDoesNotThrow(() -> JavaUtilLoggingEventLog.forFile(directoryInsteadOfFile, Level.OFF));
        assertDoesNotThrow(() -> log.info("app.started"));
        log.close();
    }

    @Test
    void recordsBelowTheLevelAreSkipped() throws IOException {
        Path dir = tempDir();
        Path file = dir.resolve("custom.log");
        Handler handler = new FlushingStreamHandler(
                Files.newOutputStream(file), new LogFormatter(false), Level.ALL);
        try (JavaUtilLoggingEventLog log = JavaUtilLoggingEventLog.create(Level.WARNING, List.of(handler))) {
            log.info("ignored");
            log.warn("kept");
        }

        List<String> lines = readLines(file);
        assertEquals(1, lines.size());
        assertTrue(lines.getFirst().contains("| WARN | kept"));
    }

    @Test
    void unpairedContextKeyDoesNotBreakLogging() throws IOException {
        Path file = tempDir().resolve("app.log");
        try (JavaUtilLoggingEventLog log = JavaUtilLoggingEventLog.forFile(file, Level.OFF)) {
            log.info("odd", "key_without_value");
        }

        assertTrue(readLines(file).getFirst().endsWith("| odd | key_without_value=<missing>"));
    }

    @Test
    void nullLogDiscardsEverythingWithoutErrors() {
        assertDoesNotThrow(() -> {
            EventLog.NOOP.info("x", "a", 1);
            EventLog.NOOP.warn("x");
            EventLog.NOOP.error("x", new RuntimeException("ignored"));
        });
    }
}