package com.rentaltracker.repository.exception;

//CHECK constraint violated (value outside the permitted set; for example, an unknown status).
public class CheckViolationException extends ConstraintViolationException{

    public CheckViolationException(String message, Throwable cause) {
        super(message, cause);
    }
}
