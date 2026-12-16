package com.rentaltracker.service;

import com.rentaltracker.domain.Credentials;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CredentialsValidatorTest {

    private final CredentialsValidator validator = new CredentialsValidator();

    @Test
    void shortPasswordIsAcceptedAtLogin() {
        // The password policy applies to registration only: the account may be older than the current policy.
        Credentials result = validator.validate(new Credentials("  liisa ", "abc"));

        assertEquals("liisa", result.username());
        assertEquals("abc", result.password());
    }

    @Test
    void blankFieldsAreRejected() {
        ValidationException noUser = assertThrows(ValidationException.class,
                () -> validator.validate(new Credentials("  ", "secret")));
        assertEquals("username", noUser.field());
        assertEquals("empty", noUser.reason());

        ValidationException noPassword = assertThrows(ValidationException.class,
                () -> validator.validate(new Credentials("liisa", "   ")));
        assertEquals("password", noPassword.field());
        assertEquals("empty", noPassword.reason());
    }

    @Test
    void passwordNeverAppearsInToString() {
        assertEquals("Credentials[username=liisa, password=***]", new Credentials("liisa", "secret").toString());
    }
}
