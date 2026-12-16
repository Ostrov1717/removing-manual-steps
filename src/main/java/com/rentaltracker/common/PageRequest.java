package com.rentaltracker.common;

public record PageRequest(int page) {

    public static final int PAGE_SIZE = 5;

    public PageRequest {
        if (page < 1) {
            throw new IllegalArgumentException(
                    "Page number starts from 1, got " + page
            );
        }
    }

    public static PageRequest firstPage() {
        return new PageRequest(1);
    }

    public long offset() {
        return (long) (page - 1) * PAGE_SIZE;
    }

    public PageRequest next() {
        return new PageRequest(page + 1);
    }

    public PageRequest previous() {
        return new PageRequest(Math.max(1, page - 1));
    }
}
