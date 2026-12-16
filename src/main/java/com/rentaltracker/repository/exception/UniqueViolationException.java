package com.rentaltracker.repository.exception;

//A UNIQUE constraint has been violated (for example, a user with that name already exists).
public class UniqueViolationException extends ConstraintViolationException{

    public UniqueViolationException(String message, Throwable cause) {
        super(message, cause);
    }
}
