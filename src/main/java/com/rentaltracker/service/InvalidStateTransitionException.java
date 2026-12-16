package com.rentaltracker.service;

import com.rentaltracker.domain.ItemStatus;

import java.util.Locale;

// The action is not permitted for the item's current status
public class InvalidStateTransitionException extends BusinessRuleException{

    public InvalidStateTransitionException(ItemStatus from, ItemAction action) {
        super(INVALID_TRANSITION, "Cannot " + action.name().toLowerCase(Locale.ROOT)
                + " an item that is " + from.name().toLowerCase(Locale.ROOT) + ".");
    }
}
