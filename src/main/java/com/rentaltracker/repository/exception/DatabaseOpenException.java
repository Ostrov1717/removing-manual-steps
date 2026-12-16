package com.rentaltracker.repository.exception;

//The database file cannot be opened: the directory is missing,
// permissions are lacking, or it is not an SQLite database.
public class DatabaseOpenException extends RepositoryException {

    public DatabaseOpenException(String message, Throwable cause) {
        super(message, cause);
    }
}
