package com.rentaltracker.service;

//The entered value failed validation (it is empty, too long, or out of range).
public class ValidationException extends BusinessRuleException {

    private final String entity;
    private final String field;

    public ValidationException(String entity, String field, String reason, String message) {
        super(reason, message); // reason: "empty", "too_long", "negative", "too_large", "not_positive"...
        this.entity = entity;
        this.field = field;
    }

    /** The entity whose input is invalid: "User", "Item" or "Rental". */
    public String entity() {
        return entity;
    }

    /** The invalid field: "username", "name", "cost", "days"... */
    public String field() {
        return field;
    }
}
