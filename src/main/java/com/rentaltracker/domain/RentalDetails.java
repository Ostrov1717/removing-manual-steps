package com.rentaltracker.domain;

import java.time.Instant;

public record RentalDetails(
        long rentalId,
        long itemId,
        String itemName,
        String renterName,
        Instant startTime,
        Instant endTime
) {
}
