package com.rentaltracker.service;

public class AuthenticationException extends BusinessRuleException {

    public static final String MESSAGE = "Invalid username or password.";

    private final String username;

    public AuthenticationException(String username, String reason) {
        super(reason, MESSAGE);
        this.username = username;
    }

    public String username() {
        return username;
    }
}
