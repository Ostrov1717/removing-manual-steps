package com.rentaltracker.service;

import com.rentaltracker.repository.exception.RepositoryException;

import java.util.function.Supplier;

// Any exception the repository throws is turned into StorageException here
final class Failures {

    private Failures() {
    }

    static <T> T storage(Supplier<T> action) {
        try {
            return action.get();
        } catch (RepositoryException e) {
            throw new StorageException(e.getMessage(), e);
        }
    }
}
