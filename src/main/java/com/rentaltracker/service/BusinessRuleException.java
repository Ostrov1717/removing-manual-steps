package com.rentaltracker.service;

public class BusinessRuleException extends RuntimeException {

    public static final String USERNAME_TAKEN = "username_taken";
    public static final String NOT_FOUND = "not_found";
    public static final String NOT_YOUR_ITEM = "not_your_item";
    public static final String NOT_AVAILABLE = "not_available";
    public static final String STILL_RENTED = "still_rented";
    public static final String ALREADY_CLOSED = "already_closed";
    public static final String CHANGED_MEANWHILE = "changed_meanwhile";
    public static final String INVALID_TRANSITION = "invalid_transition";

    private final String reason;

    public BusinessRuleException(String reason, String message) {
        super(message);
        this.reason = reason;
    }

    // Why the rule was violated, as a code: "username_taken", "not_available", "invalid_transition"...
    public String reason() {
        return reason;
    }
}
