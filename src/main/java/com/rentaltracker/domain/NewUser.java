package com.rentaltracker.domain;

// Raw input for creating a user.
public record NewUser(String username, String password) {

    @Override
    public String toString() {
        return "NewUser[username=" + username + ", password=***]"; // so that the password does not leak into logs
    }
}
