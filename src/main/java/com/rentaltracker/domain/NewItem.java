package com.rentaltracker.domain;

import java.math.BigDecimal;

// Raw input for listing an item (not yet validated).
public record NewItem(String name, String description, BigDecimal costPerDay) {
}
