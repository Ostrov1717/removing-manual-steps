package com.rentaltracker.repository;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeParseException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

// Java <-> database conversions: verified without a database.
class SqlSupportTest {

    @Test
    void time_isReadWithAndWithoutSeconds() {
        Instant expected = Instant.parse("2026-06-16T14:30:00Z");

        assertEquals(expected, SqlSupport.fromDbTime("2026-06-16 14:30"));
        assertEquals(expected, SqlSupport.fromDbTime("2026-06-16 14:30:00"));
        assertEquals(Instant.parse("2026-06-16T14:30:45Z"), SqlSupport.fromDbTime("2026-06-16 14:30:45"));
    }

    @Test
    void time_isWrittenWithoutSeconds() {
        assertEquals("2026-06-16 14:30", SqlSupport.toDbTime(Instant.parse("2026-06-16T14:30:00Z")));
    }

    @Test
    void time_garbageIsRejected() {
        for (String bad : new String[]{"garbage", "2026-06-16", "2026-06-16 14:30:00 extra", ""}) {
            assertThrows(DateTimeParseException.class, () -> SqlSupport.fromDbTime(bad), bad);
        }
    }

    @Test
    void money_roundTripsThroughCents() {
        assertEquals(1250L, SqlSupport.toCents(new BigDecimal("12.50")));
        assertEquals(0, SqlSupport.fromCents(1250L).compareTo(new BigDecimal("12.50")));
        assertThrows(ArithmeticException.class, () -> SqlSupport.toCents(new BigDecimal("1.234")));
    }
}
