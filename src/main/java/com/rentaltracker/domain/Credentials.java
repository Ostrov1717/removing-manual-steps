package com.rentaltracker.domain;

// Raw input for logging in (not yet validated).
public record Credentials(String username, String password) {

    @Override
    public String toString() {
        return "Credentials[username=" + username + ", password=***]";
    }
}
