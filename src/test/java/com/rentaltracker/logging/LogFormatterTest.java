package com.rentaltracker.logging;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.LogRecord;

import static org.junit.jupiter.api.Assertions.*;

// No database and no files usage.
class LogFormatterTest {

    private static final String EOL = System.lineSeparator();

    private static LogRecord record(Level level, String event, Map<String, Object> context) {
        LogRecord record = new LogRecord(level, event);
        record.setInstant(Instant.parse("2026-03-15T02:14:08.567Z"));
        record.setParameters(new Object[]{context});
        return record;
    }

    private static Map<String, Object> context(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }

    @Test
    void formatsRecordExactlyAsInRequirements() {
        String line = new LogFormatter(false).format(record(Level.INFO, "rental.created",
                context("rental_id", 42, "item_id", 7, "renter_id", 3)));

        assertEquals("2026-03-15T02:14:08Z | INFO | rental.created | rental_id=42 item_id=7 renter_id=3" + EOL, line);
    }

    @Test
    void mapsJavaLevelsToWarnAndError() {
        LogFormatter formatter = new LogFormatter(false);

        assertEquals("2026-03-15T02:14:08Z | WARN | validation.failed | entity=Item field=cost reason=negative" + EOL,
                formatter.format(record(Level.WARNING, "validation.failed",
                        context("entity", "Item", "field", "cost", "reason", "negative"))));
        assertEquals("2026-03-15T02:14:08Z | ERROR | db.query | op=rental.create error=constraint_violation" + EOL,
                formatter.format(record(Level.SEVERE, "db.query",
                        context("op", "rental.create", "error", "constraint_violation"))));
    }

    @Test
    void recordWithoutContextHasNoTrailingSeparator() {
        String line = new LogFormatter(false).format(record(Level.INFO, "app.stopped", context()));

        assertEquals("2026-03-15T02:14:08Z | INFO | app.stopped" + EOL, line);
    }

    @Test
    void valueWithSpacesIsQuoted() {
        assertEquals("\"Item 5 is not yours\"", LogFormatter.value("Item 5 is not yours"));
        assertEquals("\"\"", LogFormatter.value(""));
        assertEquals("plain_value", LogFormatter.value("plain_value"));
        assertEquals("42", LogFormatter.value(42));
        assertEquals("null", LogFormatter.value(null));
    }

    @Test
    void quotesAndLineBreaksCannotBreakTheLine() {
        String line = new LogFormatter(false).format(record(Level.WARNING, "rule.violated",
                context("reason", "he said \"no\"\nsecond line\ttab\\")));

        assertEquals("2026-03-15T02:14:08Z | WARN | rule.violated | reason=\"he said \\\"no\\\"\\nsecond line\\ttab\\\\\"" + EOL, line);
        // exactly one line
        assertEquals(line.indexOf(EOL), line.length() - EOL.length());
    }

    @Test
    void stackTraceIsAppendedOnlyWhenEnabled() {
        LogRecord record = record(Level.SEVERE, "unexpected", context("op", "x"));
        record.setThrown(new IllegalStateException("boom"));

        String withTrace = new LogFormatter(true).format(record);
        String withoutTrace = new LogFormatter(false).format(record);

        assertTrue(withTrace.contains("java.lang.IllegalStateException: boom"));
        assertTrue(withTrace.contains("\tat "));
        assertFalse(withoutTrace.contains("IllegalStateException"));
        assertEquals(1L, withoutTrace.lines().count());
    }
}
