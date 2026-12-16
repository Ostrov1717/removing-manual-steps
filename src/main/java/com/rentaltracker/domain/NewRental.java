package com.rentaltracker.domain;

// Raw input for renting an item (not yet validated).
public record NewRental(long itemId, int days) {
}
