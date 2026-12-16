package com.rentaltracker.domain;

import java.time.Instant;

public record User(long id, String username, Instant createdAt) {
}
