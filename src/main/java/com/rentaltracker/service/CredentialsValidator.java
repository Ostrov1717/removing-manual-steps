package com.rentaltracker.service;

import com.rentaltracker.domain.Credentials;

// The rules for the input of logging in.
public class CredentialsValidator implements Validator<Credentials> {

    @Override
    public Credentials validate(Credentials input) {
        String username = FieldRules.requiredText(UserValidator.ENTITY, "username", "Username",
                input.username(), UserValidator.MAX_USERNAME);
        if (input.password() == null || input.password().isBlank()) {
            throw new ValidationException(UserValidator.ENTITY, "password", "empty", "Password must not be empty.");
        }
        return new Credentials(username, input.password());
    }
}
