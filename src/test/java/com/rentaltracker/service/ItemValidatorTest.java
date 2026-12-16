package com.rentaltracker.service;

import com.rentaltracker.domain.NewItem;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

// Pure logic: the validator needs neither the database nor the services.
class ItemValidatorTest {

    private final ItemValidator validator = new ItemValidator();

    private static NewItem item(String name, String description, String cost) {
        return new NewItem(name, description, cost == null ? null : new BigDecimal(cost));
    }

    // Asserts that the input is rejected, and checks entity/field/reason: exactly what goes to the log.
    private void assertRejected(NewItem input, String field, String reason) {
        ValidationException e = assertThrows(ValidationException.class, () -> validator.validate(input));
        assertEquals("Item", e.entity());
        assertEquals(field, e.field());
        assertEquals(reason, e.reason());
    }

    @Test
    void validInputIsReturnedNormalized() {
        NewItem result = validator.validate(item("  Ladder  ", "  6-step  ", "5.50"));

        assertEquals("Ladder", result.name());
        assertEquals("6-step", result.description());
        assertEquals(new BigDecimal("5.50"), result.costPerDay());
    }

    @Test
    void emptyDescriptionAndNullDescriptionAreAllowed() {
        assertEquals("", validator.validate(item("Ladder", "", "5")).description());
        assertEquals("", validator.validate(item("Ladder", null, "5")).description());
        assertEquals("", validator.validate(item("Ladder", "   ", "5")).description());
    }

    @Test
    void blankNameIsRejected() {
        assertRejected(item("", "d", "5"), "name", "empty");
        assertRejected(item("    ", "d", "5"), "name", "empty");
        assertRejected(item(null, "d", "5"), "name", "empty");
    }

    @Test
    void nameLengthLimitIsInclusive() {
        validator.validate(item("x".repeat(ItemValidator.MAX_NAME), "d", "5"));
        assertRejected(item("x".repeat(ItemValidator.MAX_NAME + 1), "d", "5"), "name", "too_long");
    }

    @Test
    void descriptionLengthLimitIsInclusive() {
        validator.validate(item("n", "x".repeat(ItemValidator.MAX_DESCRIPTION), "5"));
        assertRejected(item("n", "x".repeat(ItemValidator.MAX_DESCRIPTION + 1), "5"), "description", "too_long");
    }

    @Test
    void negativeCostIsRejected() {
        assertRejected(item("n", "d", "-0.01"), "cost", "negative");
        assertRejected(item("n", "d", "-5"), "cost", "negative");
    }

    @Test
    void zeroAndMaximumCostAreAllowed() {
        validator.validate(item("n", "d", "0"));
        validator.validate(item("n", "d", "1000000"));
        validator.validate(item("n", "d", "12.500")); // trailing zero is not a third digit
    }

    @Test
    void costAboveMaximumIsRejected() {
        assertRejected(item("n", "d", "1000000.01"), "cost", "too_large");
    }

    @Test
    void moreThanTwoDecimalsIsRejected() {
        assertRejected(item("n", "d", "12.345"), "cost", "too_many_decimals");
    }

    @Test
    void missingCostIsRejected() {
        assertRejected(item("n", "d", null), "cost", "required");
    }

    @Test
    void fieldsAreCheckedInOrderAndFirstViolationWins() {
        // name and cost are both invalid: name is reported
        assertRejected(item("", "d", "-1"), "name", "empty");
    }

    @Test
    void messageIsReadableForTheUser() {
        ValidationException e = assertThrows(ValidationException.class,
                () -> validator.validate(item("n", "d", "-1")));
        assertEquals("Cost per day must not be negative.", e.getMessage());
    }
}
