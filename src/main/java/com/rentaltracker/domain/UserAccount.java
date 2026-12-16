package com.rentaltracker.domain;

// A user together with the stored password hash.
public record UserAccount(User user, String passwordHash) {

    @Override
    public String toString() {
        return "UserAccount[user=" + user + ", passwordHash=***]"; // the hash must not get into logs
    }
}
