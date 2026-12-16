package com.rentaltracker.repository;

import com.rentaltracker.common.Page;
import com.rentaltracker.common.PageRequest;
import com.rentaltracker.domain.ItemStatus;
import com.rentaltracker.domain.RentalStatus;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

// Conversions that SqlSupportTest does not cover: the page "one extra row" trick and enum <-> text mapping.
class SqlSupportPagingTest {

    @Test
    void toPage_sixRowsMeanFullPageAndNextExists() {
        Page<Integer> page = SqlSupport.toPage(List.of(1, 2, 3, 4, 5, 6), new PageRequest(1));

        assertEquals(List.of(1, 2, 3, 4, 5), page.content());
        assertTrue(page.hasNext());
        assertFalse(page.hasPrevious());
    }

    @Test
    void toPage_exactlyFiveRowsMeanNoNextPage() {
        Page<Integer> page = SqlSupport.toPage(List.of(1, 2, 3, 4, 5), new PageRequest(2));

        assertEquals(5, page.content().size());
        assertFalse(page.hasNext());
        assertTrue(page.hasPrevious());
        assertEquals(2, page.pageNumber());
    }

    @Test
    void toPage_noRowsGivesEmptyPage() {
        Page<Integer> page = SqlSupport.toPage(List.of(), new PageRequest(1));

        assertTrue(page.isEmpty());
        assertFalse(page.hasNext());
    }

    @Test
    void enums_areStoredInLowerCaseAndReadBackCaseInsensitively() {
        assertEquals("available", SqlSupport.enumToDb(ItemStatus.AVAILABLE));
        assertEquals("closed", SqlSupport.enumToDb(RentalStatus.CLOSED));

        assertEquals(ItemStatus.UNLISTED, SqlSupport.enumFromDb(ItemStatus.class, "unlisted"));
        assertEquals(RentalStatus.ACTIVE, SqlSupport.enumFromDb(RentalStatus.class, "ACTIVE"));
    }

    @Test
    void enumFromDb_unknownValueIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> SqlSupport.enumFromDb(ItemStatus.class, "lost"));
    }
}
