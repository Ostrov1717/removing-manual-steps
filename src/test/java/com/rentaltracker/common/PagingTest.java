package com.rentaltracker.common;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PagingTest {

    @Test
    void firstPageHasFiveItemsAndZeroOffset() {
        PageRequest request = PageRequest.firstPage();
        assertEquals(1, request.page());
        assertEquals(5, PageRequest.PAGE_SIZE);
        assertEquals(0, request.offset());
    }

    @Test
    void nextPageShiftsOffsetBySize() {
        assertEquals(5, PageRequest.firstPage().next().offset());
        assertEquals(10, PageRequest.firstPage().next().next().offset());
    }

    @Test
    void previousOfFirstPageStaysOnFirstPage() {
        assertEquals(PageRequest.firstPage(), PageRequest.firstPage().previous());
        assertEquals(PageRequest.firstPage(), PageRequest.firstPage().next().previous());
    }

    @Test
    void invalidRequestIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new PageRequest(-1));
        assertThrows(IllegalArgumentException.class, () -> new PageRequest(0));
    }

    @Test
    void pageKnowsAboutPreviousAndNext() {
        Page<String> first = new Page<>(List.of("a"), 1, true);
        Page<String> second = new Page<>(List.of("b"), 2, false);
        assertFalse(first.hasPrevious());
        assertTrue(first.hasNext());
        assertTrue(second.hasPrevious());
        assertFalse(second.hasNext());
    }

    @Test
    void pageContentIsDefensivelyCopied() {
        List<String> source = new ArrayList<>(List.of("a"));
        Page<String> page = new Page<>(source, 0, false);
        source.add("b");
        assertEquals(List.of("a"), page.content());
        assertThrows(UnsupportedOperationException.class, () -> page.content().add("c"));
    }

}