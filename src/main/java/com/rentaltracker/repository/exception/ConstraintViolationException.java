package com.rentaltracker.repository.exception;

// A database constraint has been violated. A specific rule identifies a subclass.
public abstract class ConstraintViolationException extends RepositoryException {

    protected ConstraintViolationException(String message, Throwable cause) {
        super(message, cause);
    }
}
