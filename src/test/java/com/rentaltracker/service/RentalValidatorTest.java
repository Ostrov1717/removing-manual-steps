package com.rentaltracker.service;

import com.rentaltracker.domain.NewRental;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RentalValidatorTest {

    private final RentalValidator validator = new RentalValidator();

    private void assertRejected(int days, String reason) {
        ValidationException e = assertThrows(ValidationException.class,
                () -> validator.validate(new NewRental(1, days)));
        assertEquals("Rental", e.entity());
        assertEquals("days", e.field());
        assertEquals(reason, e.reason());
    }

    @Test
    void daysWithinLimitsAreAllowed() {
        validator.validate(new NewRental(1, RentalValidator.MIN_DAYS));
        validator.validate(new NewRental(1, RentalValidator.MAX_DAYS));
    }

    @Test
    void zeroAndNegativeDaysAreRejected() {
        assertRejected(0, "not_positive");
        assertRejected(-1, "not_positive");
        assertRejected(Integer.MIN_VALUE, "not_positive");
    }

    @Test
    void tooManyDaysAreRejected() {
        assertRejected(RentalValidator.MAX_DAYS + 1, "too_large");
    }
}
