package com.rentaltracker.service;

import com.rentaltracker.domain.ItemStatus;

import java.util.EnumMap;
import java.util.Map;

public class ItemStateMachine {

    private static final Map<ItemStatus, Map<ItemAction, ItemStatus>> TRANSITIONS =
            new EnumMap<>(ItemStatus.class);

    static {
        allow(ItemStatus.AVAILABLE, ItemAction.RENT, ItemStatus.RENTED);
        allow(ItemStatus.AVAILABLE, ItemAction.DELIST, ItemStatus.UNLISTED);
        allow(ItemStatus.RENTED, ItemAction.RETURN, ItemStatus.AVAILABLE);
        allow(ItemStatus.RENTED, ItemAction.DELIST, ItemStatus.UNLISTED);
        allow(ItemStatus.UNLISTED, ItemAction.RELIST, ItemStatus.AVAILABLE);
        allow(ItemStatus.UNLISTED, ItemAction.RETURN, ItemStatus.UNLISTED);
    }

    private ItemStateMachine() {
    }

    private static void allow(ItemStatus from, ItemAction action, ItemStatus to) {
        TRANSITIONS.computeIfAbsent(from, s -> new EnumMap<>(ItemAction.class)).put(action, to);
    }

    public static ItemStatus initial() {
        return ItemStatus.AVAILABLE;
    }

    public static boolean canApply(ItemStatus from, ItemAction action) {
        return TRANSITIONS.getOrDefault(from, Map.of()).containsKey(action);
    }

    public static ItemStatus next(ItemStatus from, ItemAction action) {
        ItemStatus to = TRANSITIONS.getOrDefault(from, Map.of()).get(action);
        if (to == null) {
            throw new InvalidStateTransitionException(from, action);
        }
        return to;
    }
}
