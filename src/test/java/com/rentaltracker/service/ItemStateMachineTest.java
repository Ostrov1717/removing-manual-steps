package com.rentaltracker.service;

import com.rentaltracker.domain.ItemStatus;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

// The StateMachine check, it is verified without a state database: the entire transition table is checked.
class ItemStateMachineTest {

    private static final Map<String, ItemStatus> ALLOWED = Map.of(
            "AVAILABLE/RENT", ItemStatus.RENTED,
            "AVAILABLE/DELIST", ItemStatus.UNLISTED,
            "RENTED/RETURN", ItemStatus.AVAILABLE,
            "RENTED/DELIST", ItemStatus.UNLISTED,
            "UNLISTED/RELIST", ItemStatus.AVAILABLE,
            "UNLISTED/RETURN", ItemStatus.UNLISTED);

    @Test
    void newItemStartsAvailable() {
        assertEquals(ItemStatus.AVAILABLE, ItemStateMachine.initial());
    }

    @Test
    void everyCombinationMatchesTheTransitionTable() {
        for (ItemStatus from : ItemStatus.values()) {
            for (ItemAction action : ItemAction.values()) {
                ItemStatus expected = ALLOWED.get(from + "/" + action);
                if (expected != null) {
                    assertTrue(ItemStateMachine.canApply(from, action), from + " " + action);
                    assertEquals(expected, ItemStateMachine.next(from, action), from + " " + action);
                } else {
                    assertFalse(ItemStateMachine.canApply(from, action), from + " " + action);
                    assertThrows(InvalidStateTransitionException.class,
                            () -> ItemStateMachine.next(from, action), from + " " + action);
                }
            }
        }
    }
}
