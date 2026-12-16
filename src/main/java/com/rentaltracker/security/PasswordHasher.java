package com.rentaltracker.security;

// Hashing and checking of passwords.
public interface PasswordHasher {

    // Returns a salted hash of the password.
    String hash(String password);

    // Checks the password against a stored hash.
    boolean matches(String password, String passwordHash);
}
