package com.rentaltracker.infrastracture;

// Failed to load test data (file missing, database no longer empty, or SQL error).
public class SampleDataException extends RuntimeException {

    public SampleDataException(String message) {
        super(message);
    }

    public SampleDataException(String message, Throwable cause) {
        super(message, cause);
    }
}
