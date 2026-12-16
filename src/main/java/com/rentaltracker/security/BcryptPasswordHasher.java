package com.rentaltracker.security;


import com.password4j.BadParametersException;
import com.password4j.BcryptFunction;
import com.password4j.Password;
import com.password4j.types.Bcrypt;

public class BcryptPasswordHasher implements PasswordHasher {

    private static final int COST = 10;

    private final BcryptFunction function;

    public BcryptPasswordHasher() {
        this.function = BcryptFunction.getInstance(Bcrypt.B, COST);
    }

    @Override
    public String hash(String password) {
        return Password.hash(password).with(function).getResult();
    }

    @Override
    public boolean matches(String password, String passwordHash) {
        if (password == null || passwordHash == null || passwordHash.isEmpty()) {
            return false;
        }
        try {
            // The function is built from the stored hash itself (its version and cost), not from the current settings:
            // otherwise, after the cost is raised, all existing hashes would stop matching.
            BcryptFunction fromHash = BcryptFunction.getInstanceFromHash(passwordHash);
            return Password.check(password, passwordHash).with(fromHash);
        } catch (BadParametersException e) {
            return false; // not a bcrypt hash
        }
    }
}
