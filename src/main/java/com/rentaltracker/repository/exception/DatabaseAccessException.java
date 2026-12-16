package com.rentaltracker.repository.exception;

//Any other failure encountered while working with a database for
// which there is no specific type (e.g., locked, table missing, etc.).
public class DatabaseAccessException extends RepositoryException {

    public DatabaseAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
