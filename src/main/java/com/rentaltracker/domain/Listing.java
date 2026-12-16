package com.rentaltracker.domain;

import java.math.BigDecimal;
import java.time.Instant;

// An item as seen by other users
public record Listing(
        long id,
        String name,
        String description,
        BigDecimal costPerDay,
        ItemStatus status,
        long ownerId,
        String ownerName,
        Instant createdAt
) {
}
