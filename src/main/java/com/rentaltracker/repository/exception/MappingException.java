package com.rentaltracker.repository.exception;

//The string could not be converted into a domain object (unexpected NULL,
// unknown status, or invalid time format)
public class MappingException extends RepositoryException {

    public MappingException(String message, Throwable cause) {
        super(message, cause);
    }
}
