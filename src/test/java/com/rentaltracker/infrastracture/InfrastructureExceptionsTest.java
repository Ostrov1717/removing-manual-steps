package com.rentaltracker.infrastracture;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class InfrastructureExceptionsTest {

    @Test
    void sampleDataException_withMessageOnly() {
        SampleDataException e = new SampleDataException("not empty");

        assertEquals("not empty", e.getMessage());
        assertNull(e.getCause());
        assertInstanceOf(RuntimeException.class, e);
    }

    @Test
    void sampleDataException_withMessageAndCause() {
        Throwable cause = new java.io.IOException("disk");

        SampleDataException e = new SampleDataException("Cannot read", cause);

        assertEquals("Cannot read", e.getMessage());
        assertSame(cause, e.getCause());
    }

    @Test
    void databaseUnavailableException_keepsMessageAndCause() {
        Throwable cause = new java.sql.SQLException("cannot open");

        DatabaseUnavailableException e = new DatabaseUnavailableException("Cannot open database 'x'", cause);

        assertEquals("Cannot open database 'x'", e.getMessage());
        assertSame(cause, e.getCause());
        assertInstanceOf(RuntimeException.class, e);
    }
}
