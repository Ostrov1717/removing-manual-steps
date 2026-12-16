package com.rentaltracker.service;

import com.rentaltracker.domain.NewUser;

import java.nio.charset.StandardCharsets;

// The rules for a valid User at registration: the username and the password.
public class UserValidator implements Validator<NewUser> {

    public static final String ENTITY = "User";
    public static final int MAX_USERNAME = 50;
    public static final int DEFAULT_MIN_PASSWORD_LENGTH = 4;
    // bcrypt uses only the first 72 bytes of a password and silently ignores the rest:
    public static final int MAX_PASSWORD_BYTES = 72;

    @Override
    public NewUser validate(NewUser input) {
        String username = FieldRules.requiredText(ENTITY, "username", "Username", input.username(), MAX_USERNAME);
        String password = password(input.password());
        return new NewUser(username, password);
    }

    // The password is NOT trimmed: spaces at the edges are legitimate characters of a password.
    private String password(String value) {
        if (value == null || value.isBlank()) {
            throw new ValidationException(ENTITY, "password", "empty", "Password must not be empty.");
        }
        if (value.codePointCount(0, value.length()) < DEFAULT_MIN_PASSWORD_LENGTH) {
            throw new ValidationException(ENTITY, "password", "too_short",
                    "Password must be at least " + DEFAULT_MIN_PASSWORD_LENGTH + " characters.");
        }
        if (value.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new ValidationException(ENTITY, "password", "too_long",
                    "Password is too long: at most " + MAX_PASSWORD_BYTES
                            + " bytes (non-Latin letters take 2 bytes each).");
        }
        return value;
    }
}
