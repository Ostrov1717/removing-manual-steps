package com.rentaltracker.domain;

import java.math.BigDecimal;
import java.time.Instant;

public record Item(
        long id,
        long ownerId,
        String name,
        String description,
        BigDecimal costPerDay,
        ItemStatus status,
        Instant createdAt
) {
}
