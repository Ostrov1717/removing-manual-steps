package com.rentaltracker.repository.exception;

//The record was not found where the calling code expected it to be.
public class RecordNotFoundException extends RepositoryException {

    public RecordNotFoundException(String message) {
        super(message);
    }
}
