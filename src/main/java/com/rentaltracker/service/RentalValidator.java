package com.rentaltracker.service;

import com.rentaltracker.domain.NewRental;


// The rules for a valid Rental input that can be checked without the database.
// Whether the item exists and whether it belongs to the renter are business rules: they need data and are in the service.
public final class RentalValidator implements Validator<NewRental> {

    public static final String ENTITY = "Rental";
    public static final int MIN_DAYS = 1;
    public static final int MAX_DAYS = 365;

    @Override
    public NewRental validate(NewRental input) {
        if (input.days() < MIN_DAYS) {
            throw new ValidationException(ENTITY, "days", "not_positive",
                    "Rental period must be at least " + MIN_DAYS + " day.");
        }
        if (input.days() > MAX_DAYS) {
            throw new ValidationException(ENTITY, "days", "too_large",
                    "Rental period must be at most " + MAX_DAYS + " days.");
        }
        return input;
    }
}
