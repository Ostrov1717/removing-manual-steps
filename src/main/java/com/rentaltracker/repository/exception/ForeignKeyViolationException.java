package com.rentaltracker.repository.exception;

//Foreign key violation (reference to a non-existent row)
public class ForeignKeyViolationException extends ConstraintViolationException {

    public ForeignKeyViolationException(String message, Throwable cause) {
        super(message, cause);
    }
}
