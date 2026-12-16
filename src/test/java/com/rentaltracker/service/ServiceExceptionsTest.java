package com.rentaltracker.service;

import com.rentaltracker.domain.ItemStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ServiceExceptionsTest {

    @Test
    void invalidTransition_explainsWhatWasAttemptedOnWhichStatus() {
        InvalidStateTransitionException e = new InvalidStateTransitionException(ItemStatus.RENTED, ItemAction.RENT);

        assertEquals("Cannot rent an item that is rented.", e.getMessage());
    }

    @Test
    void invalidTransitionAndValidationErrors_areBusinessRuleViolations() {
        assertInstanceOf(BusinessRuleException.class,
                new InvalidStateTransitionException(ItemStatus.UNLISTED, ItemAction.DELIST));
        assertInstanceOf(BusinessRuleException.class, new ValidationException("test","test","test","bad"));
    }

    @Test
    void everyBusinessRuleException_carriesAStableReasonCodeSeparateFromTheMessage() {
        BusinessRuleException plain = new BusinessRuleException(BusinessRuleException.USERNAME_TAKEN, "Username 'bob' is already taken.");
        InvalidStateTransitionException transition = new InvalidStateTransitionException(ItemStatus.RENTED, ItemAction.RENT);

        assertEquals("username_taken", plain.reason());
        assertEquals("Username 'bob' is already taken.", plain.getMessage());
        assertEquals("invalid_transition", transition.reason());
        assertEquals("negative", new ValidationException("Item", "cost", "negative", "bad").reason());
        assertEquals("wrong_password", new AuthenticationException("bob", "wrong_password").reason());
        assertEquals(AuthenticationException.MESSAGE, new AuthenticationException("bob", "wrong_password").getMessage());
    }

    @Test
    void storageException_keepsMessageAndCause() {
        Throwable cause = new RuntimeException("root");

        StorageException withCause = new StorageException("Cannot read", cause);
        StorageException withoutCause = new StorageException("Inconsistent data");

        assertEquals("Cannot read", withCause.getMessage());
        assertSame(cause, withCause.getCause());
        assertEquals("Inconsistent data", withoutCause.getMessage());
        assertNull(withoutCause.getCause());
        assertFalse(((Object) withCause) instanceof BusinessRuleException, "a storage failure is not the user's mistake");
    }

    @Test
    void stateMachineThrowsTheSameMessage() {
        InvalidStateTransitionException e = org.junit.jupiter.api.Assertions.assertThrows(
                InvalidStateTransitionException.class,
                () -> ItemStateMachine.next(ItemStatus.UNLISTED, ItemAction.RENT));

        assertEquals("Cannot rent an item that is unlisted.", e.getMessage());
    }
}
