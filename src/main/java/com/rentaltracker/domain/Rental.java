package com.rentaltracker.domain;

import java.time.Instant;

public record Rental(
        long id,
        long itemId,
        long renterId,
        Instant startTime,
        Instant endTime,
        Instant returnedAt,
        RentalStatus status
) {
}
