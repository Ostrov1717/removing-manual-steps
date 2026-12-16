package com.rentaltracker.common;

import java.util.List;

public record Page<T>(List<T> content, int pageNumber, boolean hasNext) {

    public Page {
        content = List.copyOf(content);
    }

    public boolean hasPrevious() {
        return pageNumber > 1;
    }

    public boolean isEmpty() {
        return content.isEmpty();
    }
}
