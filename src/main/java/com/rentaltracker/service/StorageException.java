package com.rentaltracker.service;

// The data store failed This is the only storage-related exception for the layers above the service layer
public class StorageException extends RuntimeException {

    public StorageException(String message) {
        super(message);
    }

    public StorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
