package com.rentaltracker.repository;

import com.rentaltracker.repository.exception.*;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Shape of the exception hierarchy that ConsoleApp.safely() relies on when it picks a message.
class RepositoryExceptionsTest {

    @Test
    void recordNotFound_hasMessageAndNoCause() {
        RecordNotFoundException e = new RecordNotFoundException("Item 7 not found");

        assertEquals("Item 7 not found", e.getMessage());
        assertNull(e.getCause());
        assertInstanceOf(RepositoryException.class, e);
        assertInstanceOf(RuntimeException.class, e);
    }

    @Test
    void repositoryException_canBeCreatedWithMessageOnly() {
        RepositoryException e = new RepositoryException("plain") { };

        assertEquals("plain", e.getMessage());
        assertNull(e.getCause());
    }

    @Test
    void repositoryException_keepsMessageAndCause() {
        Throwable cause = new IllegalStateException("root");

        RepositoryException e = new RepositoryException("wrapped", cause) { };

        assertEquals("wrapped", e.getMessage());
        assertSame(cause, e.getCause());
    }

    @Test
    void everyExceptionWithCause_keepsMessageAndCause() {
        Throwable cause = new RuntimeException("root");

        List<RepositoryException> all = List.of(
                new CheckViolationException("m", cause),
                new DatabaseAccessException("m", cause),
                new DatabaseOpenException("m", cause),
                new ForeignKeyViolationException("m", cause),
                new MappingException("m", cause),
                new NotNullViolationException("m", cause),
                new UniqueViolationException("m", cause));

        for (RepositoryException e : all) {
            assertEquals("m", e.getMessage(), e.getClass().getSimpleName());
            assertSame(cause, e.getCause(), e.getClass().getSimpleName());
        }
    }

    @Test
    void constraintViolations_shareOneBaseTypeAndOthersDoNot() {
        Throwable cause = new RuntimeException();

        assertTrue(new CheckViolationException("m", cause) instanceof ConstraintViolationException);
        assertTrue(new ForeignKeyViolationException("m", cause) instanceof ConstraintViolationException);
        assertTrue(new NotNullViolationException("m", cause) instanceof ConstraintViolationException);
        assertTrue(new UniqueViolationException("m", cause) instanceof ConstraintViolationException);

        RepositoryException[] others = {
                new DatabaseAccessException("m", cause),
                new DatabaseOpenException("m", cause),
                new MappingException("m", cause),
                new RecordNotFoundException("m")};
        for (RepositoryException e : others) {
            assertFalse(e instanceof ConstraintViolationException, e.getClass().getSimpleName());
        }
    }
}
