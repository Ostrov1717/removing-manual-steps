package com.rentaltracker.repository.exception;

//The NOT NULL constraint has been violated (a required field has not been set).
public class NotNullViolationException extends ConstraintViolationException {

    public NotNullViolationException(String message, Throwable cause) {
        super(message, cause);
    }
}
