package com.rentaltracker.service;

import com.rentaltracker.domain.NewItem;

import java.math.BigDecimal;

public final class ItemValidator implements Validator<NewItem> {

    public static final String ENTITY = "Item";
    public static final int MAX_NAME = 100;
    public static final int MAX_DESCRIPTION = 500;
    public static final BigDecimal MAX_COST = new BigDecimal("1000000");


    @Override
    public NewItem validate(NewItem input) {
        String name = FieldRules.requiredText(ENTITY, "name", "Item name", input.name(), MAX_NAME);
        String description = FieldRules.optionalText(ENTITY, "description", "Description", input.description(), MAX_DESCRIPTION);
        BigDecimal cost = cost(input.costPerDay());
        return new NewItem(name, description, cost);
    }

    private static BigDecimal cost(BigDecimal value) {
        if (value == null) {
            throw new ValidationException(ENTITY, "cost", "required", "Cost per day is required.");
        }
        if (value.signum() < 0) {
            throw new ValidationException(ENTITY, "cost", "negative", "Cost per day must not be negative.");
        }
        if (value.compareTo(MAX_COST) > 0) {
            throw new ValidationException(ENTITY, "cost", "too_large",
                    "Cost per day must be at most " + MAX_COST.toPlainString() + ".");
        }
        if (value.stripTrailingZeros().scale() > 2) {
            throw new ValidationException(ENTITY, "cost", "too_many_decimals",
                    "Cost per day: at most two digits after the decimal point.");
        }
        return value;
    }
}
